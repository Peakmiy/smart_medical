import fnmatch
import json
import math
import os
import tempfile
import time
import unittest
from pathlib import Path
from unittest.mock import patch

import aiosqlite
import httpx
from langchain_core.messages import AIMessage, AIMessageChunk, HumanMessage
from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

from app.agents import triage_agent
from app.agents.triage_agent import _build_system_prompt, get_history, stream_triage
from app.cache import (
    TriageCacheService,
    classify_cacheable_response,
    compute_dept_hash,
    evaluate_cache_eligibility,
    extract_drug_signature,
    is_semantic_candidate_safe,
    normalize_query,
)
from app.main import app


class _FakeAsyncRedis:
    """轻量内存模拟 Async Redis，覆盖 get/set/incr/hincrby/hgetall/scan_iter/delete/ping。"""

    def __init__(self, fail_all: bool = False):
        self.fail_all = fail_all
        self.kv: dict[str, tuple[str, float | None]] = {}
        self.hashes: dict[str, dict[str, int]] = {}

    def _check(self):
        if self.fail_all:
            raise ConnectionError("redis down")

    def _purge_if_expired(self, key: str):
        item = self.kv.get(key)
        if item and item[1] is not None and item[1] <= time.time():
            self.kv.pop(key, None)

    async def ping(self):
        self._check()
        return True

    async def get(self, key: str):
        self._check()
        self._purge_if_expired(key)
        item = self.kv.get(key)
        return item[0] if item else None

    async def set(self, key: str, value: str, ex: int | None = None):
        self._check()
        exp = time.time() + ex if ex is not None else None
        self.kv[key] = (str(value), exp)
        return True

    async def incr(self, key: str):
        self._check()
        cur = await self.get(key)
        nxt = int(cur or 0) + 1
        self.kv[key] = (str(nxt), None)
        return nxt

    async def hincrby(self, name: str, key: str, amount: int = 1):
        self._check()
        bucket = self.hashes.setdefault(name, {})
        bucket[key] = bucket.get(key, 0) + amount
        return bucket[key]

    async def hgetall(self, name: str):
        self._check()
        return {k: str(v) for k, v in self.hashes.get(name, {}).items()}

    async def scan_iter(self, match: str = "*", count: int = 100):
        self._check()
        for k in list(self.kv.keys()):
            self._purge_if_expired(k)
            if k in self.kv and fnmatch.fnmatch(k, match):
                yield k

    async def delete(self, *keys: str):
        self._check()
        removed = 0
        for k in keys:
            if k in self.kv:
                del self.kv[k]
                removed += 1
        return removed


def _semantic_embed(text: str) -> list[float]:
    """确定性语义向量：故意让“头孢喝酒”与“头孢喝牛奶”极度接近，用于验证实体安全护栏。"""
    t = text.lower()
    axes = [
        ("甲硝唑", "双硫仑", "喝酒", "饮酒", "酒精"),
        ("头孢", "喝酒", "饮酒", "牛奶", "喝奶"),
        ("挂号", "超时", "15分钟", "未支付", "取消", "退号", "退款"),
        ("胃镜", "抽血", "空腹", "禁食", "检查"),
        ("干咳", "低烧", "喉咙痛", "咳嗽", "呼吸内科"),
        ("奥美拉唑", "饭前", "饭后", "空腹"),
    ]
    vec = [0.02] * len(axes)
    for idx, kws in enumerate(axes):
        for kw in kws:
            if kw in t:
                vec[idx] += 1.0
    norm = math.sqrt(sum(v * v for v in vec)) or 1.0
    return [v / norm for v in vec]


async def _fake_embed_query(text: str) -> list[float]:
    return _semantic_embed(text)


class TriageCacheGuardrailTest(unittest.TestCase):
    def test_normalize_query_strips_punctuation_and_fillers(self):
        self.assertEqual(
            normalize_query("请问，吃甲硝唑期间能喝酒吗？"),
            normalize_query("吃甲硝唑期间能喝酒"),
        )
        self.assertNotEqual(
            normalize_query("甲硝唑能喝酒吗"),
            normalize_query("甲硝唑不能喝酒吗"),
        )

    def test_quick_prompts_from_frontend_all_pass_guardrails(self):
        quick_prompts = [
            "持续干咳两天，伴随轻微低烧和喉咙痛，应该挂什么科？",
            "最近一周饭后经常胃胀、反酸，偶尔上腹部隐痛",
            "吃甲硝唑期间能喝酒吗？有哪些用药安全禁忌？",
            "做无痛胃镜和抽血检查前需要空腹多久？需要注意什么？",
            "挂号后超时未支付会怎样？已支付的预约可以退号退款吗？",
            "上下楼梯时右膝关节酸痛，久坐起身时有轻微弹响",
        ]
        for q in quick_prompts:
            decision = evaluate_cache_eligibility(q)
            self.assertTrue(decision.cacheable, f"快捷提问应允许走缓存: {q}, reason={decision.bypass_reason}")
            self.assertTrue(decision.allow_semantic, f"快捷提问应允许 L2 语义缓存: {q}")

    def test_guardrails_block_red_flags_special_populations_and_realtime_queries(self):
        cases = [
            ("突发剧烈胸痛伴大汗淋漓", "RED_FLAG"),
            ("突然一侧肢体无力和口角歪斜", "RED_FLAG"),
            ("怀孕3个月感冒发烧能吃布洛芬吗", "SPECIAL_POPULATION"),
            ("3岁小孩发烧39度应该挂什么科", "SPECIAL_POPULATION"),
            ("78岁老人反复头晕挂什么科", "SPECIAL_POPULATION"),
            ("明天消化内科还有号吗", "REALTIME_OR_PRIVATE"),
            ("帮我查一下我的预约记录", "REALTIME_OR_PRIVATE"),
            ("林浩医生什么时候出诊", "REALTIME_OR_PRIVATE"),
            ("你好", "TOO_SHORT"),
        ]
        for q, expected_reason in cases:
            decision = evaluate_cache_eligibility(q)
            self.assertFalse(decision.cacheable, f"应拦截: {q}")
            self.assertEqual(decision.bypass_reason, expected_reason, f"拦截原因不符: {q}")

    def test_drug_entity_and_action_guardrail_blocks_dangerous_cross_matches(self):
        d_cefa_alc = evaluate_cache_eligibility("吃头孢期间能喝酒吗")
        d_cefa_milk = evaluate_cache_eligibility("吃头孢期间能喝牛奶吗")
        self.assertEqual(d_cefa_alc.drug_entities, ("头孢",))
        self.assertIn("ALCOHOL", d_cefa_alc.drug_actions)
        self.assertIn("DAIRY_BEVERAGE", d_cefa_milk.drug_actions)

        # “头孢喝牛奶” 严禁命中 “头孢喝酒”
        self.assertFalse(
            is_semantic_candidate_safe(
                decision=d_cefa_milk,
                cached_category="DRUG_MANUAL",
                cached_drug_entities_csv=",".join(d_cefa_alc.drug_entities),
                cached_drug_actions_csv=",".join(d_cefa_alc.drug_actions),
            )
        )

        # 同药名 + 同动作维度应放行（别名归一化：优甲乐 == 左甲状腺素钠）
        d_euthyrox = evaluate_cache_eligibility("吃优甲乐能喝牛奶吗")
        d_levo = evaluate_cache_eligibility("左甲状腺素钠片可以和豆浆一起喝吗")
        self.assertEqual(d_euthyrox.drug_entities, ("左甲状腺素钠",))
        self.assertEqual(d_levo.drug_entities, ("左甲状腺素钠",))
        self.assertTrue(
            is_semantic_candidate_safe(
                decision=d_euthyrox,
                cached_category="DRUG_MANUAL",
                cached_drug_entities_csv=",".join(d_levo.drug_entities),
                cached_drug_actions_csv=",".join(d_levo.drug_actions),
            )
        )

        # 不同药名不可交叉命中
        drugs, _ = extract_drug_signature("阿莫西林能喝酒吗")
        self.assertEqual(drugs, ("阿莫西林",))
        self.assertFalse(
            is_semantic_candidate_safe(
                decision=evaluate_cache_eligibility("阿莫西林能喝酒吗"),
                cached_category="DRUG_MANUAL",
                cached_drug_entities_csv="甲硝唑",
                cached_drug_actions_csv="ALCOHOL",
            )
        )

    def test_write_time_whitelist_rules(self):
        decision = evaluate_cache_eligibility("吃甲硝唑期间能喝酒吗")
        structured = "### 症状分析\n常见原因分析内容超过六十个字符用于测试校验逻辑。\n### 推荐科室\n- 首选科室：呼吸内科\n### 推荐理由\n呼吸内科对口。\n### 注意事项\n- 危险信号：呼吸困难立即急诊。"

        # 1. 调用了实时/隐私工具 -> 绝不缓存
        cat, ttl, allow_l2 = classify_cacheable_response(
            decision, structured, [], {"query_schedule_availability"}, 86400, 43200, 7200
        )
        self.assertIsNone(cat)
        self.assertEqual(ttl, 0)
        self.assertFalse(allow_l2)

        # 2. 本地 RAG DRUG_MANUAL -> L1 + L2, 24h
        cat, ttl, allow_l2 = classify_cacheable_response(
            decision,
            "甲硝唑服药期间及停药后7天内严禁饮酒，防止双硫仑样反应。",
            [{"docId": 1, "category": "DRUG_MANUAL"}],
            {"search_medical_knowledge"},
            86400,
            43200,
            7200,
        )
        self.assertEqual(cat, "DRUG_MANUAL")
        self.assertEqual(ttl, 86400)
        self.assertTrue(allow_l2)

        # 2b. 本地 RAG 命中 + 模型顺带调用 tavily_search 补充 -> 仍归类本地 RAG 并写入 L1 + L2
        cat, ttl, allow_l2 = classify_cacheable_response(
            evaluate_cache_eligibility("发烧可以吃布洛芬吗？"),
            "发烧时符合退热条件可服用布洛芬，具体禁忌请以本院药品说明书和医师指导为准。",
            [{"docId": 2, "category": "DRUG_MANUAL"}],
            {"search_medical_knowledge", "tavily_search"},
            86400,
            43200,
            7200,
        )
        self.assertEqual(cat, "DRUG_MANUAL")
        self.assertEqual(ttl, 86400)
        self.assertTrue(allow_l2)

        # 3. 联网搜索兜底 -> 仅 L1, 2h
        cat, ttl, allow_l2 = classify_cacheable_response(
            decision,
            "联网检索到的相关医学科普说明内容，提示服药期间需严格遵循医嘱并注意饮食禁忌。",
            [],
            {"tavily_search"},
            86400,
            43200,
            7200,
        )
        self.assertEqual(cat, "WEB_SEARCH")
        self.assertEqual(ttl, 7200)
        self.assertFalse(allow_l2)

        # 4. 模糊追问 (B) / 闲聊 (E) -> 不缓存
        cat, ttl, allow_l2 = classify_cacheable_response(
            evaluate_cache_eligibility("最近总觉得有点不太对劲"),
            "请问您具体是哪个部位不舒服呢？持续多久了？",
            [],
            set(),
            86400,
            43200,
            7200,
        )
        self.assertIsNone(cat)

    def test_system_prompt_prefix_stability_across_patients(self):
        depts = [{"name": "呼吸内科", "description": "咳嗽发热"}]
        p1 = _build_system_prompt(departments=depts, patient_name="张小明")
        p2 = _build_system_prompt(departments=depts, patient_name="李小红")

        # 静态规则与科室目录前置，日期与患者身份后置 -> 两人共享长前缀
        self.assertLess(p1.index("【本院当前已开设的科室目录（重要）】"), p1.index("【当前时间基准】"))
        self.assertLess(p1.index("【严格禁止】"), p1.index("【当前登录患者身份与隐私边界（严格遵守）】"))
        prefix_len = 0
        for c1, c2 in zip(p1, p2):
            if c1 == c2:
                prefix_len += 1
            else:
                break
        self.assertGreater(prefix_len, 1800)


class TriageCacheServiceTest(unittest.IsolatedAsyncioTestCase):
    def setUp(self):
        self._old_token = os.environ.get("AI_INTERNAL_TOKEN")
        os.environ["AI_INTERNAL_TOKEN"] = "unit-test-secret-token"
        self._tmp_dir = tempfile.TemporaryDirectory()
        self.fake_redis = _FakeAsyncRedis()
        self.cache = TriageCacheService(
            persist_dir=self._tmp_dir.name,
            collection_name="test_triage_cache",
            redis_client=self.fake_redis,
            embed_query_fn=_fake_embed_query,
            embedding_configured_fn=lambda: True,
            enabled=True,
            semantic_threshold=0.93,
            ttl_guide=86400,
            ttl_triage=43200,
            ttl_web=7200,
        )
        self.depts = [{"name": "呼吸内科", "description": "咳嗽、发热"}]

    def tearDown(self):
        self.cache._chroma_collection = None
        self.cache._chroma_client = None
        if self._old_token is None:
            os.environ.pop("AI_INTERNAL_TOKEN", None)
        else:
            os.environ["AI_INTERNAL_TOKEN"] = self._old_token
        try:
            self._tmp_dir.cleanup()
        except OSError:
            pass

    async def test_l1_exact_hit_and_l2_semantic_hit_and_entity_blocking(self):
        sources = [{"docId": 5, "title": "口腔专科药品说明书", "category": "DRUG_MANUAL", "score": 0.92}]
        answer = "服用甲硝唑期间及停药后 7 天内严禁饮酒，避免引发双硫仑样反应。"

        # 首次未命中
        miss = await self.cache.lookup("吃甲硝唑期间能喝酒吗？", self.depts, is_first_turn=True)
        self.assertFalse(miss.hit)

        # 写入缓存
        stored = await self.cache.store(
            prompt="吃甲硝唑期间能喝酒吗？",
            content=answer,
            sources=sources,
            departments=self.depts,
            tools_used={"search_medical_knowledge"},
            decision=miss.decision,
            query_embedding=miss.query_embedding,
        )
        self.assertTrue(stored)

        # 标点/语气词不同但归一化一致 -> L1 精确命中
        l1 = await self.cache.lookup("请问吃甲硝唑期间能喝酒", self.depts, is_first_turn=True)
        self.assertTrue(l1.hit)
        self.assertEqual(l1.layer, "L1")
        self.assertEqual(l1.content, answer)
        self.assertEqual(l1.sources, sources)

        # 同义不同表达 -> L2 语义命中（并回填 L1）
        l2 = await self.cache.lookup("服用甲硝唑可以饮酒吗", self.depts, is_first_turn=True)
        self.assertTrue(l2.hit)
        self.assertEqual(l2.layer, "L2")
        self.assertGreaterEqual(l2.similarity or 0.0, 0.93)
        self.assertEqual(l2.content, answer)

        # 第二次问同一表达 -> 命中刚回填的 L1
        l1_after_l2 = await self.cache.lookup("服用甲硝唑可以饮酒吗", self.depts, is_first_turn=True)
        self.assertTrue(l1_after_l2.hit)
        self.assertEqual(l1_after_l2.layer, "L1")

        # 危险交叉场景：写入“头孢能喝酒吗”，再问“头孢能喝牛奶吗”必须不命中 L2
        cefa_miss = await self.cache.lookup("吃头孢期间能喝酒吗", self.depts, is_first_turn=True)
        await self.cache.store(
            prompt="吃头孢期间能喝酒吗",
            content="头孢类抗生素服药期间严禁饮酒，防范双硫仑样反应。",
            sources=[{"docId": 6, "category": "DRUG_MANUAL"}],
            departments=self.depts,
            tools_used={"search_medical_knowledge"},
            decision=cefa_miss.decision,
            query_embedding=cefa_miss.query_embedding,
        )
        cefa_milk = await self.cache.lookup("吃头孢期间能喝牛奶吗", self.depts, is_first_turn=True)
        self.assertFalse(cefa_milk.hit)

    async def test_department_fingerprint_and_knowledge_invalidation_isolate_stale_entries(self):
        miss = await self.cache.lookup("挂号后超时未支付会怎样", self.depts, is_first_turn=True)
        await self.cache.store(
            prompt="挂号后超时未支付会怎样",
            content="下单后超过15分钟未支付将自动取消并释放号源。",
            sources=[{"docId": 2, "category": "HOSPITAL_GUIDE"}],
            departments=self.depts,
            tools_used={"search_medical_knowledge"},
            decision=miss.decision,
            query_embedding=miss.query_embedding,
        )

        # 院内科室列表变化 -> dept_hash 改变，自动隔离
        changed_depts = self.depts + [{"name": "耳鼻喉科", "description": "新开科室"}]
        self.assertNotEqual(compute_dept_hash(self.depts), compute_dept_hash(changed_depts))
        after_dept_change = await self.cache.lookup("挂号后超时未支付会怎样", changed_depts, is_first_turn=True)
        self.assertFalse(after_dept_change.hit)

        # 知识库更新触发 invalidate_all -> 递增 kb_version 并清空 L1 & L2
        cleared = await self.cache.invalidate_all(reason="knowledge_upsert:2")
        self.assertEqual(cleared["kb_version"], 2)
        self.assertGreaterEqual(cleared["cleared_l1"], 1)
        self.assertGreaterEqual(cleared["cleared_l2"], 1)

        after_clear = await self.cache.lookup("挂号后超时未支付会怎样", self.depts, is_first_turn=True)
        self.assertFalse(after_clear.hit)

    async def test_redis_failure_degrades_gracefully_to_l2_only(self):
        degraded_cache = TriageCacheService(
            persist_dir=self._tmp_dir.name,
            collection_name="test_triage_cache_degraded",
            redis_client=_FakeAsyncRedis(fail_all=True),
            embed_query_fn=_fake_embed_query,
            embedding_configured_fn=lambda: True,
            enabled=True,
        )
        miss = await degraded_cache.lookup("挂号后超时未支付会怎样", self.depts, is_first_turn=True)
        self.assertFalse(miss.hit)

        ok = await degraded_cache.store(
            prompt="挂号后超时未支付会怎样",
            content="挂号下单后超过15分钟未支付将自动取消订单并立即释放号源。",
            sources=[{"docId": 9, "category": "HOSPITAL_GUIDE"}],
            departments=self.depts,
            tools_used={"search_medical_knowledge"},
            decision=miss.decision,
            query_embedding=miss.query_embedding,
        )
        self.assertTrue(ok)

        hit = await degraded_cache.lookup("挂号超时没付款会怎么样", self.depts, is_first_turn=True)
        self.assertTrue(hit.hit)
        self.assertEqual(hit.layer, "L2")
        stats = await degraded_cache.get_stats()
        self.assertFalse(stats["redis_connected"])
        self.assertEqual(stats["l2_hits"], 1)
        degraded_cache._chroma_collection = None
        degraded_cache._chroma_client = None

    async def test_stream_triage_cache_hit_backfills_checkpointer_and_bypasses_turn2(self):
        sqlite_path = Path(self._tmp_dir.name) / "test_checkpoints.db"
        conn = await aiosqlite.connect(str(sqlite_path))
        cp = AsyncSqliteSaver(conn)
        await cp.setup()

        llm_calls: list[str] = []

        class _FakeAgent:
            async def astream(self, inputs, config, context=None, stream_mode=None):
                msg_text = inputs["messages"][0].content
                llm_calls.append(msg_text)
                yield ("custom", {"sources": [{"docId": 7, "title": "就医指南", "category": "HOSPITAL_GUIDE", "score": 0.91}]})
                yield ("messages", (AIMessageChunk(content="下单后超过15分钟未支付将自动取消并释放号源。"), {}))
                # 模拟 LangGraph 写回本轮对话
                await self.aupdate_state(
                    config,
                    {"messages": [HumanMessage(content=msg_text), AIMessage(content="下单后超过15分钟未支付将自动取消并释放号源。")]},
                )

            async def aupdate_state(self, config, values):
                put_cfg = {
                    "configurable": {
                        "thread_id": config["configurable"]["thread_id"],
                        "checkpoint_ns": "",
                    }
                }
                existing = await cp.aget_tuple(put_cfg)
                prev_msgs = list((existing.checkpoint.get("channel_values") or {}).get("messages") or []) if existing and existing.checkpoint else []
                new_msgs = prev_msgs + list(values.get("messages") or [])
                checkpoint = {
                    "v": 1,
                    "id": f"cp-{len(new_msgs)}",
                    "ts": "2026-12-24T00:00:00Z",
                    "channel_values": {"messages": new_msgs},
                    "channel_versions": {"messages": len(new_msgs)},
                    "versions_seen": {},
                }
                await cp.aput(put_cfg, checkpoint, {"source": "update", "step": len(new_msgs)}, {})

        fake_agent = _FakeAgent()

        async def _noop_init():
            pass

        with (
            patch.object(triage_agent, "_ensure_initialized", side_effect=_noop_init),
            patch.object(triage_agent, "_agent", fake_agent),
            patch.object(triage_agent, "_checkpointer", cp),
            patch.object(triage_agent, "get_triage_cache", return_value=self.cache),
        ):
            # 会话 1 首轮：未命中 -> 调 LLM -> 写入缓存
            frames1 = [f async for f in stream_triage("挂号后超时未支付会怎样？", "thread-a", departments=self.depts)]
            self.assertEqual(len(llm_calls), 1)
            self.assertTrue(any("event: sources" in f for f in frames1))
            self.assertFalse(any("event: meta" in f for f in frames1))

            # 会话 2 首轮问相同问题：命中 L1 缓存，不调 LLM，发出 meta + sources + delta + done，且补写记忆
            frames2 = [f async for f in stream_triage("挂号后超时未支付会怎样", "thread-b", departments=self.depts)]
            self.assertEqual(len(llm_calls), 1)
            self.assertTrue(any("event: meta" in f and '"cached": true' in f for f in frames2))
            self.assertTrue(any("event: sources" in f for f in frames2))
            self.assertTrue(any("event: done" in f for f in frames2))

            history_b = await get_history("thread-b")
            self.assertEqual(len(history_b), 2)
            self.assertEqual(history_b[0]["role"], "user")
            self.assertEqual(history_b[1]["role"], "assistant")

            # 会话 2 第 2 轮（即使问同一个可缓存问题）：多轮跳过缓存，直连 LLM
            _frames3 = [f async for f in stream_triage("挂号后超时未支付会怎样", "thread-b", departments=self.depts)]
            self.assertEqual(len(llm_calls), 2)

        await conn.close()

    async def test_http_cache_stats_and_clear_endpoints(self):
        transport = httpx.ASGITransport(app=app)
        headers = {"X-Internal-Token": "unit-test-secret-token"}

        with patch("app.api.v1.knowledge.get_triage_cache", return_value=self.cache):
            async with httpx.AsyncClient(transport=transport, base_url="http://test") as client:
                stats_resp = await client.get("/api/v1/knowledge/cache/stats", headers=headers)
                self.assertEqual(stats_resp.status_code, 200)
                body = stats_resp.json()
                self.assertTrue(body["enabled"])
                self.assertTrue(body["redis_connected"])
                self.assertEqual(body["kb_version"], 1)

                clear_resp = await client.delete("/api/v1/knowledge/cache", headers=headers)
                self.assertEqual(clear_resp.status_code, 200)
                self.assertEqual(clear_resp.json()["kb_version"], 2)

    async def test_real_langgraph_agent_aupdate_state_backfill_readable_by_get_history(self):
        """验证真实 LangChain create_agent + AsyncSqliteSaver 下的缓存回写可被 get_history 正确读取。"""
        from langchain.agents import create_agent
        from langchain_core.language_models.fake_chat_models import GenericFakeChatModel

        sqlite_path = Path(self._tmp_dir.name) / "real_lg.db"
        conn = await aiosqlite.connect(str(sqlite_path))
        cp = AsyncSqliteSaver(conn)
        await cp.setup()
        real_agent = create_agent(
            model=GenericFakeChatModel(messages=iter([AIMessage(content="ok")])),
            tools=[],
            checkpointer=cp,
        )

        async def _noop_init():
            pass

        with (
            patch.object(triage_agent, "_ensure_initialized", side_effect=_noop_init),
            patch.object(triage_agent, "_agent", real_agent),
            patch.object(triage_agent, "_checkpointer", cp),
        ):
            self.assertTrue(await triage_agent._is_first_turn("real-thread-1"))
            await triage_agent._backfill_cached_turn(
                "real-thread-1",
                "吃甲硝唑期间能喝酒吗",
                "服用甲硝唑期间及停药后 7 天内严禁饮酒，避免引发双硫仑样反应。",
            )
            self.assertFalse(await triage_agent._is_first_turn("real-thread-1"))
            history = await get_history("real-thread-1")
            self.assertEqual(len(history), 2)
            self.assertEqual(history[0], {"role": "user", "content": "吃甲硝唑期间能喝酒吗"})
            self.assertEqual(
                history[1],
                {"role": "assistant", "content": "服用甲硝唑期间及停药后 7 天内严禁饮酒，避免引发双硫仑样反应。"},
            )

        await conn.close()


if __name__ == "__main__":
    unittest.main()
