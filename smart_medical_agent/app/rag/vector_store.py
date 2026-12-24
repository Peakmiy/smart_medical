"""基于 Chroma 本地持久化的医疗知识库向量存储与余弦相似度检索引擎。"""

from __future__ import annotations

import asyncio
import os
from collections.abc import Awaitable, Callable
from pathlib import Path
from typing import Any

import chromadb
from chromadb.config import Settings

from app.common.logger import logger
from app.rag.chunker import split_medical_markdown
from app.rag.embeddings import (
    EmbeddingNotConfiguredError,
    embed_query,
    embed_texts,
    get_embedding_config,
    is_embedding_configured,
)

DEFAULT_CHROMA_DIR = Path(__file__).resolve().parent.parent.parent / "db" / "chroma"
COLLECTION_NAME = "smart_medical_knowledge"

CATEGORY_LABELS: dict[str, str] = {
    "TRIAGE_GUIDE": "临床分诊指南",
    "DRUG_MANUAL": "院内药品说明书",
    "HOSPITAL_GUIDE": "本院就医指南",
}

_CATEGORY_ALIASES: dict[str, str] = {
    "TRIAGE_GUIDE": "TRIAGE_GUIDE",
    "TRIAGE": "TRIAGE_GUIDE",
    "分诊指南": "TRIAGE_GUIDE",
    "临床分诊指南": "TRIAGE_GUIDE",
    "DRUG_MANUAL": "DRUG_MANUAL",
    "DRUG": "DRUG_MANUAL",
    "药品说明书": "DRUG_MANUAL",
    "院内药品说明书": "DRUG_MANUAL",
    "用药指南": "DRUG_MANUAL",
    "HOSPITAL_GUIDE": "HOSPITAL_GUIDE",
    "HOSPITAL": "HOSPITAL_GUIDE",
    "就医指南": "HOSPITAL_GUIDE",
    "本院就医指南": "HOSPITAL_GUIDE",
    "医院规则": "HOSPITAL_GUIDE",
}


def normalize_category(category: str | None) -> str | None:
    if not category or not isinstance(category, str):
        return None
    raw = category.strip()
    if not raw or raw.upper() == "ALL":
        return None
    return _CATEGORY_ALIASES.get(raw.upper()) or _CATEGORY_ALIASES.get(raw)


def category_label(category: str | None) -> str:
    norm = normalize_category(category)
    if norm and norm in CATEGORY_LABELS:
        return CATEGORY_LABELS[norm]
    return str(category or "医学知识")


def _default_top_k() -> int:
    try:
        return max(1, min(int(os.getenv("RAG_TOP_K", "4")), 12))
    except ValueError:
        return 4


def _default_min_score() -> float:
    try:
        return max(0.0, min(float(os.getenv("RAG_MIN_SCORE", "0.35")), 1.0))
    except ValueError:
        return 0.35


def _make_snippet(content: str, max_len: int = 180) -> str:
    compact = " ".join((content or "").split())
    if len(compact) <= max_len:
        return compact
    return compact[:max_len].rstrip() + "..."


class MedicalKnowledgeStore:
    """封装 Chroma PersistentClient 的医疗知识库增删改查与余弦相似度检索。"""

    def __init__(
        self,
        persist_dir: Path | str | None = None,
        collection_name: str = COLLECTION_NAME,
        embed_texts_fn: Callable[[list[str]], Awaitable[list[list[float]]]] | None = None,
        embed_query_fn: Callable[[str], Awaitable[list[float]]] | None = None,
    ) -> None:
        self.persist_dir = Path(persist_dir) if persist_dir else DEFAULT_CHROMA_DIR
        self.collection_name = collection_name
        self._embed_texts_fn = embed_texts_fn or embed_texts
        self._embed_query_fn = embed_query_fn or embed_query
        self._client: chromadb.ClientAPI | None = None
        self._collection = None
        self._write_lock: asyncio.Lock | None = None

    def _get_lock(self) -> asyncio.Lock:
        if self._write_lock is None:
            self._write_lock = asyncio.Lock()
        return self._write_lock

    def _ensure_collection_sync(self):
        if self._client is None:
            self.persist_dir.mkdir(parents=True, exist_ok=True)
            self._client = chromadb.PersistentClient(
                path=str(self.persist_dir),
                settings=Settings(anonymized_telemetry=False),
            )
        if self._collection is None:
            self._collection = self._client.get_or_create_collection(
                name=self.collection_name,
                metadata={"hnsw:space": "cosine"},
                embedding_function=None,
            )
        return self._collection

    def _delete_doc_sync(self, doc_id: int) -> int:
        col = self._ensure_collection_sync()
        existing = col.get(where={"doc_id": int(doc_id)}, include=[])
        ids = existing.get("ids") or []
        if ids:
            col.delete(ids=ids)
        return len(ids)

    def _upsert_chunks_sync(
        self,
        doc_id: int,
        ids: list[str],
        embeddings: list[list[float]],
        documents: list[str],
        metadatas: list[dict[str, Any]],
    ) -> None:
        col = self._ensure_collection_sync()
        self._delete_doc_sync(doc_id)
        if ids:
            col.upsert(
                ids=ids,
                embeddings=embeddings,
                documents=documents,
                metadatas=metadatas,
            )

    def _reset_collection_sync(self) -> None:
        if self._client is None:
            self._ensure_collection_sync()
        assert self._client is not None
        try:
            self._client.delete_collection(name=self.collection_name)
        except Exception:
            pass
        self._collection = self._client.get_or_create_collection(
            name=self.collection_name,
            metadata={"hnsw:space": "cosine"},
            embedding_function=None,
        )

    async def upsert_document(
        self,
        doc_id: int,
        title: str,
        category: str,
        content: str,
        source: str | None = None,
    ) -> dict[str, Any]:
        """切分并向量化单篇知识库文档，原子替换该 doc_id 在 Chroma 中的旧切片。"""
        norm_cat = normalize_category(category) or "HOSPITAL_GUIDE"
        chunks = split_medical_markdown(title=title, content=content)
        if not chunks:
            async with self._get_lock():
                await asyncio.to_thread(self._delete_doc_sync, int(doc_id))
            return {"doc_id": int(doc_id), "chunk_count": 0}

        texts = [c.content for c in chunks]
        vectors = await self._embed_texts_fn(texts)
        if len(vectors) != len(chunks):
            raise RuntimeError(
                f"Embedding 返回向量数({len(vectors)})与切片数({len(chunks)})不一致"
            )

        ids = [f"doc_{int(doc_id)}_chunk_{c.chunk_index}" for c in chunks]
        metadatas = [
            {
                "doc_id": int(doc_id),
                "title": (title or "").strip(),
                "category": norm_cat,
                "category_label": category_label(norm_cat),
                "source": (source or "").strip(),
                "section": c.section,
                "chunk_index": c.chunk_index,
            }
            for c in chunks
        ]

        async with self._get_lock():
            await asyncio.to_thread(
                self._upsert_chunks_sync,
                int(doc_id),
                ids,
                vectors,
                texts,
                metadatas,
            )

        logger.info(
            f"[RAG] 文档入库成功: doc_id={doc_id}, title={title}, category={norm_cat}, chunks={len(chunks)}"
        )
        return {"doc_id": int(doc_id), "chunk_count": len(chunks)}

    async def delete_document(self, doc_id: int) -> dict[str, Any]:
        """从 Chroma 中删除指定文档的全部切片。"""
        async with self._get_lock():
            deleted = await asyncio.to_thread(self._delete_doc_sync, int(doc_id))
        logger.info(f"[RAG] 文档切片已删除: doc_id={doc_id}, deleted_chunks={deleted}")
        return {"doc_id": int(doc_id), "deleted_chunks": deleted}

    async def rebuild_all(self, documents: list[dict[str, Any]]) -> dict[str, Any]:
        """清空集合并全量重建索引，逐篇返回成功/失败详情供 MySQL 回写索引状态。"""
        async with self._get_lock():
            await asyncio.to_thread(self._reset_collection_sync)

            results: list[dict[str, Any]] = []
            success_count = 0
            failed_count = 0
            total_chunks = 0

            for doc in documents:
                doc_id = int(doc["doc_id"])
                title = str(doc.get("title") or "").strip()
                category = normalize_category(doc.get("category")) or "HOSPITAL_GUIDE"
                content = str(doc.get("content") or "")
                source = str(doc.get("source") or "").strip()

                try:
                    chunks = split_medical_markdown(title=title, content=content)
                    if not chunks:
                        results.append(
                            {
                                "doc_id": doc_id,
                                "success": True,
                                "chunk_count": 0,
                                "error": None,
                            }
                        )
                        success_count += 1
                        continue

                    texts = [c.content for c in chunks]
                    vectors = await self._embed_texts_fn(texts)
                    ids = [f"doc_{doc_id}_chunk_{c.chunk_index}" for c in chunks]
                    metadatas = [
                        {
                            "doc_id": doc_id,
                            "title": title,
                            "category": category,
                            "category_label": category_label(category),
                            "source": source,
                            "section": c.section,
                            "chunk_index": c.chunk_index,
                        }
                        for c in chunks
                    ]
                    await asyncio.to_thread(
                        self._upsert_chunks_sync,
                        doc_id,
                        ids,
                        vectors,
                        texts,
                        metadatas,
                    )
                    total_chunks += len(chunks)
                    success_count += 1
                    results.append(
                        {
                            "doc_id": doc_id,
                            "success": True,
                            "chunk_count": len(chunks),
                            "error": None,
                        }
                    )
                except Exception as exc:
                    failed_count += 1
                    logger.warning(f"[RAG] 重建索引单篇失败: doc_id={doc_id}, err={exc}")
                    results.append(
                        {
                            "doc_id": doc_id,
                            "success": False,
                            "chunk_count": 0,
                            "error": str(exc)[:450],
                        }
                    )

        logger.info(
            f"[RAG] 全量重建完成: total={len(documents)}, success={success_count}, "
            f"failed={failed_count}, total_chunks={total_chunks}"
        )
        return {
            "total_documents": len(documents),
            "success_count": success_count,
            "failed_count": failed_count,
            "total_chunks": total_chunks,
            "results": results,
        }

    def _query_sync(
        self,
        query_embedding: list[float],
        n_results: int,
        where: dict[str, Any] | None,
    ) -> dict[str, Any]:
        col = self._ensure_collection_sync()
        count = col.count()
        if count <= 0:
            return {"documents": [[]], "metadatas": [[]], "distances": [[]]}
        kwargs: dict[str, Any] = {
            "query_embeddings": [query_embedding],
            "n_results": min(n_results, count),
            "include": ["documents", "metadatas", "distances"],
        }
        if where:
            kwargs["where"] = where
        return col.query(**kwargs)

    async def search(
        self,
        query: str,
        category: str | None = None,
        top_k: int | None = None,
        min_score: float | None = None,
    ) -> list[dict[str, Any]]:
        """执行纯向量余弦相似度检索，按阈值过滤并按相似度降序返回。"""
        cleaned_query = (query or "").strip()
        if not cleaned_query:
            return []

        k = max(1, min(top_k if top_k is not None else _default_top_k(), 12))
        threshold = max(0.0, min(min_score if min_score is not None else _default_min_score(), 1.0))
        norm_cat = normalize_category(category)
        where = {"category": norm_cat} if norm_cat else None

        query_vec = await self._embed_query_fn(cleaned_query)
        if not query_vec:
            return []

        raw = await asyncio.to_thread(self._query_sync, query_vec, k, where)
        docs = (raw.get("documents") or [[]])[0]
        metas = (raw.get("metadatas") or [[]])[0]
        dists = (raw.get("distances") or [[]])[0]

        hits: list[dict[str, Any]] = []
        for content, meta, dist in zip(docs, metas, dists):
            if not content:
                continue
            score = round(max(0.0, 1.0 - float(dist)), 4)
            if score < threshold:
                continue
            m = meta or {}
            cat_code = str(m.get("category") or "")
            hits.append(
                {
                    "doc_id": m.get("doc_id"),
                    "title": str(m.get("title") or "院内医疗知识"),
                    "category": cat_code,
                    "category_label": str(m.get("category_label") or category_label(cat_code)),
                    "source": str(m.get("source") or ""),
                    "section": str(m.get("section") or ""),
                    "chunk_index": m.get("chunk_index", 0),
                    "score": score,
                    "snippet": _make_snippet(content, 180),
                    "content": content,
                }
            )

        hits.sort(key=lambda item: item["score"], reverse=True)
        return hits

    def _stats_sync(self) -> dict[str, Any]:
        col = self._ensure_collection_sync()
        total_chunks = col.count()
        doc_ids: set[int] = set()
        category_counts: dict[str, int] = {k: 0 for k in CATEGORY_LABELS}

        if total_chunks > 0:
            data = col.get(include=["metadatas"])
            for meta in data.get("metadatas") or []:
                if not isinstance(meta, dict):
                    continue
                if meta.get("doc_id") is not None:
                    doc_ids.add(int(meta["doc_id"]))
                cat = str(meta.get("category") or "")
                if cat:
                    category_counts[cat] = category_counts.get(cat, 0) + 1

        cfg = get_embedding_config()
        return {
            "embedding_configured": is_embedding_configured(),
            "embedding_model": str(cfg["model"]),
            "embedding_base_url": str(cfg["base_url"]),
            "collection_name": self.collection_name,
            "total_chunks": total_chunks,
            "indexed_documents": len(doc_ids),
            "category_chunks": category_counts,
            "default_top_k": _default_top_k(),
            "default_min_score": _default_min_score(),
        }

    async def get_stats(self) -> dict[str, Any]:
        return await asyncio.to_thread(self._stats_sync)


_store: MedicalKnowledgeStore | None = None


def get_knowledge_store() -> MedicalKnowledgeStore:
    global _store
    if _store is None:
        _store = MedicalKnowledgeStore()
    return _store


__all__ = [
    "CATEGORY_LABELS",
    "EmbeddingNotConfiguredError",
    "MedicalKnowledgeStore",
    "category_label",
    "get_knowledge_store",
    "normalize_category",
]
