import base64
import json
import math
import os
import tempfile
import unittest
from types import SimpleNamespace
from unittest.mock import AsyncMock, patch

import httpx

from app.agents.triage_agent import _build_system_prompt
from app.main import app
from app.rag.chunker import split_medical_markdown
from app.rag.embeddings import EmbeddingNotConfiguredError, embed_texts
from app.rag.vector_store import MedicalKnowledgeStore
from app.tools.hospital_tools import search_medical_knowledge


def _deterministic_embed(text: str) -> list[float]:
    """基于关键词簇的确定性离线向量，用于测试 Chroma 余弦相似度与分类过滤。"""
    t = text.lower()
    axes = [
        ("甲硝唑", "双硫仑", "喝酒", "酒精", "智齿"),
        ("奥美拉唑", "空腹", "反酸", "胃镜", "胃食管反流"),
        ("挂号费", "超时", "15分钟", "退号", "退款", "取药核销码"),
        ("胸痛", "120", "急诊", "呼吸困难", "心血管"),
        ("二甲双胍", "造影剂", "血糖", "糖尿病"),
        ("左甲状腺素", "牛奶", "豆浆", "甲减"),
    ]
    vec = [0.05] * len(axes)
    for idx, keywords in enumerate(axes):
        for kw in keywords:
            if kw in t:
                vec[idx] += 1.0
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [v / norm for v in vec]


async def _fake_embed_texts(texts: list[str]) -> list[list[float]]:
    return [_deterministic_embed(t) for t in texts]


async def _fake_embed_query(text: str) -> list[float]:
    return _deterministic_embed(text)


class RagKnowledgeTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self._old_token = os.environ.get("AI_INTERNAL_TOKEN")
        os.environ["AI_INTERNAL_TOKEN"] = "unit-test-secret-token"
        self._tmp_dir = tempfile.TemporaryDirectory()
        self.store = MedicalKnowledgeStore(
            persist_dir=self._tmp_dir.name,
            collection_name="test_medical_knowledge",
            embed_texts_fn=_fake_embed_texts,
            embed_query_fn=_fake_embed_query,
        )

    def tearDown(self):
        # 释放 Chroma 客户端引用后再清理临时目录（Windows 文件句柄安全）
        self.store._collection = None
        self.store._client = None
        if self._old_token is None:
            os.environ.pop("AI_INTERNAL_TOKEN", None)
        else:
            os.environ["AI_INTERNAL_TOKEN"] = self._old_token
        try:
            self._tmp_dir.cleanup()
        except OSError:
            pass

    def test_markdown_chunker_preserves_heading_and_splits_long_sections(self):
        md = (
            "# 药品说明书\n\n"
            "## 甲硝唑片\n"
            "服药期间及停药后7天内严禁饮酒，严禁合用藿香正气水。\n\n"
            "## 奥美拉唑肠溶胶囊\n"
            + ("早餐前30分钟空腹整粒吞服，不可嚼碎。" * 35)
        )
        chunks = split_medical_markdown("药品说明书", md, chunk_size=300, chunk_overlap=40)
        self.assertGreaterEqual(len(chunks), 3)
        self.assertEqual(chunks[0].section, "甲硝唑片")
        self.assertIn("【药品说明书 - 甲硝唑片】", chunks[0].content)
        self.assertTrue(all("奥美拉唑肠溶胶囊" in c.content for c in chunks[1:]))

    async def test_embed_texts_batches_by_dashscope_limit(self):
        captured_batches: list[int] = []

        class _FakeEmbeddings:
            async def create(self, model: str, input: list[str]):
                captured_batches.append(len(input))
                return SimpleNamespace(
                    data=[SimpleNamespace(index=i, embedding=[0.1, 0.2]) for i in range(len(input))]
                )

        fake_client = SimpleNamespace(embeddings=_FakeEmbeddings())
        with patch("app.rag.embeddings._get_client", return_value=(fake_client, "text-embedding-v3", 10)):
            vectors = await embed_texts([f"文本{i}" for i in range(23)])

        self.assertEqual(len(vectors), 23)
        self.assertEqual(captured_batches, [10, 10, 3])

    async def test_chroma_upsert_search_filter_delete_and_rebuild(self):
        res1 = await self.store.upsert_document(
            doc_id=101,
            title="口腔专科药品说明书",
            category="DRUG_MANUAL",
            source="drug-04.md",
            content="## 甲硝唑片\n服药期间及停药7天内严禁喝酒与含酒精饮品，防止双硫仑样反应。",
        )
        res2 = await self.store.upsert_document(
            doc_id=102,
            title="挂号与退号规则指南",
            category="HOSPITAL_GUIDE",
            source="hospital-01.md",
            content="## 超时未支付规则\n下单后超过15分钟未支付自动取消并释放号源；已支付未就诊支持全额退款。",
        )
        self.assertEqual(res1["chunk_count"], 1)
        self.assertEqual(res2["chunk_count"], 1)

        hits = await self.store.search("吃甲硝唑期间能喝酒吗", category="DRUG_MANUAL", top_k=3, min_score=0.5)
        self.assertEqual(len(hits), 1)
        self.assertEqual(hits[0]["doc_id"], 101)
        self.assertEqual(hits[0]["category_label"], "院内药品说明书")
        self.assertGreaterEqual(hits[0]["score"], 0.8)

        # 分类过滤应隔离其他类别文档
        wrong_cat_hits = await self.store.search(
            "吃甲硝唑期间能喝酒吗", category="HOSPITAL_GUIDE", top_k=3, min_score=0.6
        )
        self.assertEqual(wrong_cat_hits, [])

        # 删除文档后不可再命中
        del_res = await self.store.delete_document(101)
        self.assertEqual(del_res["deleted_chunks"], 1)
        after_del = await self.store.search("吃甲硝唑期间能喝酒吗", top_k=3, min_score=0.6)
        self.assertEqual(after_del, [])

        # 全量重建
        rebuild_res = await self.store.rebuild_all(
            [
                {
                    "doc_id": 201,
                    "title": "心血管分诊指南",
                    "category": "TRIAGE_GUIDE",
                    "source": "triage-01.md",
                    "content": "## 心血管内科\n突发剧烈胸痛伴大汗和呼吸困难应立即拨打120急诊。",
                }
            ]
        )
        self.assertEqual(rebuild_res["success_count"], 1)
        self.assertEqual(rebuild_res["failed_count"], 0)
        stats = await self.store.get_stats()
        self.assertEqual(stats["total_chunks"], 1)
        self.assertEqual(stats["indexed_documents"], 1)

    async def test_search_medical_knowledge_tool_emits_status_and_sources(self):
        await self.store.upsert_document(
            doc_id=301,
            title="常用药品说明书",
            category="DRUG_MANUAL",
            content="## 甲硝唑片\n服药期间严禁饮酒，防止双硫仑样反应。",
        )
        events: list[dict] = []
        runtime = SimpleNamespace(context={}, stream_writer=events.append)

        with patch("app.tools.hospital_tools.get_knowledge_store", return_value=self.store):
            raw = await search_medical_knowledge.coroutine(
                runtime=runtime,
                query="甲硝唑 喝酒",
                category="DRUG_MANUAL",
                top_k=3,
            )

        data = json.loads(raw)
        self.assertTrue(data["hit"])
        self.assertEqual(data["total"], 1)
        self.assertTrue(any("status" in e for e in events))
        source_events = [e["sources"] for e in events if "sources" in e]
        self.assertEqual(len(source_events), 1)
        self.assertEqual(source_events[0][0]["docId"], 301)
        self.assertEqual(source_events[0][0]["categoryLabel"], "院内药品说明书")

    async def test_search_medical_knowledge_graceful_fallback_when_unconfigured(self):
        events: list[dict] = []
        runtime = SimpleNamespace(context={}, stream_writer=events.append)
        fake_store = SimpleNamespace(
            search=AsyncMock(side_effect=EmbeddingNotConfiguredError("missing key"))
        )

        with patch("app.tools.hospital_tools.get_knowledge_store", return_value=fake_store):
            raw = await search_medical_knowledge.coroutine(runtime=runtime, query="甲硝唑")

        data = json.loads(raw)
        self.assertFalse(data["hit"])
        self.assertFalse(data["configured"])
        self.assertIn("web_search", data["message"])

    async def test_knowledge_http_endpoints_auth_and_crud(self):
        transport = httpx.ASGITransport(app=app)
        headers = {"X-Internal-Token": "unit-test-secret-token"}

        with (
            patch("app.api.v1.knowledge.get_knowledge_store", return_value=self.store),
            patch(
                "app.api.v1.knowledge.get_triage_cache",
                return_value=SimpleNamespace(
                    invalidate_all=AsyncMock(return_value={"kb_version": 2, "cleared_l1": 0, "cleared_l2": 0}),
                    get_stats=AsyncMock(return_value={"enabled": True}),
                ),
            ),
        ):
            async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
                # 缺少内部令牌返回 403
                unauth = await client.get("/api/v1/knowledge/stats")
                self.assertEqual(unauth.status_code, 403)

                up = await client.post(
                    "/api/v1/knowledge/upsert",
                    headers=headers,
                    json={
                        "doc_id": 501,
                        "title": "内分泌药品说明书",
                        "category": "DRUG_MANUAL",
                        "source": "drug-02.md",
                        "content": "## 左甲状腺素钠片\n早餐前空腹送服，切忌与牛奶豆浆同服。",
                    },
                )
                self.assertEqual(up.status_code, 200)
                self.assertEqual(up.json()["chunk_count"], 1)

                search = await client.post(
                    "/api/v1/knowledge/search",
                    headers=headers,
                    json={"query": "左甲状腺素钠能和牛奶一起吃吗", "top_k": 3, "min_score": 0.4},
                )
                self.assertEqual(search.status_code, 200)
                self.assertEqual(search.json()["total"], 1)

                bad_pdf = await client.post(
                    "/api/v1/knowledge/parse-pdf",
                    headers=headers,
                    json={
                        "filename": "broken.pdf",
                        "content_base64": base64.b64encode(b"not-a-pdf").decode("ascii"),
                    },
                )
                self.assertEqual(bad_pdf.status_code, 400)

    def test_system_prompt_includes_rag_priority_and_drug_guide_mode(self):
        prompt = _build_system_prompt(departments=[], patient_name="张小明")
        self.assertIn("search_medical_knowledge", prompt)
        self.assertIn("DRUG_MANUAL", prompt)
        self.assertIn("HOSPITAL_GUIDE", prompt)
        self.assertIn("用药安全咨询 / 本院就医与检查流程问答", prompt)


if __name__ == "__main__":
    unittest.main()
