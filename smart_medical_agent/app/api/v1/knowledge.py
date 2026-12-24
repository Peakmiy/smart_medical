import asyncio

from fastapi import APIRouter, Depends, HTTPException

from app.cache import get_triage_cache
from app.common.auth import verify_internal_token
from app.common.logger import logger
from app.models.schemas import (
    KnowledgeRebuildRequest,
    KnowledgeSearchTestRequest,
    KnowledgeUpsertRequest,
    PdfParseRequest,
)
from app.rag import (
    EmbeddingNotConfiguredError,
    extract_text_from_pdf_base64,
    get_knowledge_store,
)

router = APIRouter(dependencies=[Depends(verify_internal_token)])


@router.get("/stats")
async def get_knowledge_stats():
    """获取 Chroma 向量库、Embedding 配置与导诊两级缓存统计。"""
    store = get_knowledge_store()
    stats = await store.get_stats()
    try:
        stats["triage_cache"] = await get_triage_cache().get_stats()
    except Exception as exc:
        logger.warning(f"[RAG API] 获取导诊缓存统计失败（已忽略）: {exc}")
        stats["triage_cache"] = None
    return stats


@router.get("/cache/stats")
async def get_triage_cache_stats():
    """获取导诊两级缓存（L1 Redis + L2 Chroma）运行统计。"""
    return await get_triage_cache().get_stats()


@router.delete("/cache")
async def clear_triage_cache():
    """手动清空全部导诊缓存并递增知识库版本号。"""
    return await get_triage_cache().invalidate_all(reason="admin_manual_clear")


@router.post("/upsert")
async def upsert_knowledge_document(request: KnowledgeUpsertRequest):
    """切分并向量化单篇知识库文档写入 Chroma，并自动失效旧导诊缓存。"""
    store = get_knowledge_store()
    try:
        result = await store.upsert_document(
            doc_id=request.doc_id,
            title=request.title,
            category=request.category,
            content=request.content,
            source=request.source,
        )
        await get_triage_cache().invalidate_all(reason=f"knowledge_upsert:{request.doc_id}")
        return result
    except EmbeddingNotConfiguredError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception(f"[RAG API] 单篇文档入库失败: doc_id={request.doc_id}")
        raise HTTPException(status_code=500, detail=f"向量索引构建失败：{exc}") from exc


@router.delete("/documents/{doc_id}")
async def delete_knowledge_document(doc_id: int):
    """删除 Chroma 中指定文档的全部向量切片，并自动失效旧导诊缓存。"""
    store = get_knowledge_store()
    try:
        result = await store.delete_document(doc_id)
        await get_triage_cache().invalidate_all(reason=f"knowledge_delete:{doc_id}")
        return result
    except Exception as exc:
        logger.exception(f"[RAG API] 删除文档切片失败: doc_id={doc_id}")
        raise HTTPException(status_code=500, detail=f"删除向量切片失败：{exc}") from exc


@router.post("/rebuild")
async def rebuild_knowledge_index(request: KnowledgeRebuildRequest):
    """清空 Chroma 集合并按传入的启用文档列表全量重建向量索引，并自动失效旧导诊缓存。"""
    store = get_knowledge_store()
    payload = [doc.model_dump() for doc in request.documents]
    try:
        result = await store.rebuild_all(payload)
        await get_triage_cache().invalidate_all(reason="knowledge_rebuild")
        return result
    except Exception as exc:
        logger.exception("[RAG API] 全量重建索引失败")
        raise HTTPException(status_code=500, detail=f"重建向量索引失败：{exc}") from exc


@router.post("/search")
async def search_knowledge_test(request: KnowledgeSearchTestRequest):
    """在线检索命中测试（供管理端可视化调试相似度与命中片段）。"""
    store = get_knowledge_store()
    try:
        hits = await store.search(
            query=request.query,
            category=request.category,
            top_k=request.top_k,
            min_score=request.min_score,
        )
        return {
            "query": request.query,
            "category": request.category,
            "top_k": request.top_k,
            "min_score": request.min_score,
            "total": len(hits),
            "hits": hits,
        }
    except EmbeddingNotConfiguredError as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception("[RAG API] 检索测试失败")
        raise HTTPException(status_code=500, detail=f"知识库检索失败：{exc}") from exc


@router.post("/parse-pdf")
async def parse_pdf_document(request: PdfParseRequest):
    """解析上传的 PDF 文件并提取纯文本，供管理端导入知识库。"""
    try:
        text = await asyncio.to_thread(extract_text_from_pdf_base64, request.content_base64)
        return {
            "filename": request.filename,
            "char_count": len(text),
            "content": text,
        }
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except Exception as exc:
        logger.exception(f"[RAG API] PDF 解析失败: filename={request.filename}")
        raise HTTPException(status_code=400, detail=f"PDF 解析失败：{exc}") from exc
