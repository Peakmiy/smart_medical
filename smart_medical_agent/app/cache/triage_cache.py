"""导诊两级缓存引擎：L1 Redis 归一化精确缓存 + L2 Chroma 高阈值语义缓存。

关键特性：
1. 自动隔离：绑定院内科室目录指纹 dept_hash 与知识库版本号 kb_version；
2. 医疗安全：读写均过 guardrails 医疗安全护栏，药品类 L2 强制实体与禁忌维度一致；
3. 写准入白名单：基于 Agent 实际工具调用轨迹，严格排除实时号源/医生/个人预约、模糊追问与闲聊；
4. 优雅降级：Redis 或 Embedding 未配置/不可用时自动降级，绝不阻断导诊主流程。
"""

from __future__ import annotations

import asyncio
import hashlib
import json
import os
import time
from collections.abc import Awaitable, Callable
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

import chromadb
from chromadb.config import Settings
from dotenv import load_dotenv
from redis.asyncio import Redis

from app.cache.guardrails import (
    GuardrailDecision,
    evaluate_cache_eligibility,
    is_semantic_candidate_safe,
)
from app.common.logger import logger
from app.rag.embeddings import (
    EmbeddingNotConfiguredError,
    embed_query,
    is_embedding_configured,
)

load_dotenv()

DEFAULT_CHROMA_DIR = Path(__file__).resolve().parent.parent.parent / "db" / "chroma"
CACHE_COLLECTION_NAME = "smart_medical_triage_cache"
CACHE_SCHEMA_VERSION = "v1"
CACHE_KEY_PREFIX = "ai:triage:cache"

# 实时或隐私工具集合：只要本次对话调用了其中任意一个，结果绝对不写入缓存
FORBIDDEN_CACHE_TOOLS = frozenset(
    {
        "query_schedule_availability",
        "search_doctors",
        "get_my_appointments",
    }
)


def _env_bool(name: str, default: bool = True) -> bool:
    raw = os.getenv(name)
    if raw is None:
        return default
    return raw.strip().lower() not in ("0", "false", "no", "off")


def _env_int(name: str, default: int, min_val: int = 1) -> int:
    try:
        return max(min_val, int(os.getenv(name, str(default))))
    except ValueError:
        return default


def _env_float(name: str, default: float, lo: float = 0.0, hi: float = 1.0) -> float:
    try:
        return max(lo, min(float(os.getenv(name, str(default))), hi))
    except ValueError:
        return default


def compute_dept_hash(departments: list[dict[str, Any]] | None) -> str:
    """根据院内科室目录生成稳定指纹，科室变更时自动隔离旧缓存。"""
    if not departments:
        return "default"
    normalized = sorted(
        {
            (
                str(d.get("name") or "").strip(),
                str(d.get("description") or "").strip(),
            )
            for d in departments
            if isinstance(d, dict) and str(d.get("name") or "").strip()
        }
    )
    if not normalized:
        return "default"
    raw = json.dumps(normalized, ensure_ascii=False, separators=(",", ":"))
    return hashlib.sha256(raw.encode("utf-8")).hexdigest()[:12]


def is_structured_triage_response(content: str | None) -> bool:
    """判断回复是否为 (A) 标准结构化四板块症状导诊。"""
    if not content or len(content.strip()) < 60:
        return False
    return (
        "### 症状分析" in content
        and "### 推荐科室" in content
        and "### 注意事项" in content
    )


def classify_cacheable_response(
    decision: GuardrailDecision,
    content: str,
    sources: list[dict[str, Any]] | None,
    tools_used: set[str] | None,
    ttl_guide: int,
    ttl_triage: int,
    ttl_web: int,
) -> tuple[str | None, int, bool]:
    """按严格白名单判定生成结果是否可写缓存。

    返回：(category, ttl_seconds, allow_l2)；若 category 为 None 表示不写入缓存。
    """
    if not decision.cacheable or not content or len(content.strip()) < 20:
        return None, 0, False

    used = tools_used or set()
    if used & FORBIDDEN_CACHE_TOOLS:
        return None, 0, False

    has_web_search = any(
        "tavily" in t.lower() or t.lower() == "web_search" for t in used
    )
    has_rag_sources = bool(sources)

    # 1. 本地 RAG 命中（药品说明书 / 本院就医指南 / 临床分诊指南）
    #    只要已命中本院权威 RAG，即使模型顺带调用 web_search 做补充说明，仍允许写入 L1 + L2
    if has_rag_sources:
        primary_cat = str((sources or [{}])[0].get("category") or "").upper()
        if primary_cat == "HOSPITAL_GUIDE":
            return "HOSPITAL_GUIDE", ttl_guide, True
        if primary_cat == "DRUG_MANUAL":
            # 药品类进 L2 语义缓存必须提取到了明确药名实体，供后续实体护栏校验
            allow_l2 = bool(decision.drug_entities)
            return "DRUG_MANUAL", ttl_guide, allow_l2
        if primary_cat == "TRIAGE_GUIDE" and is_structured_triage_response(content):
            return "TRIAGE_GUIDE", ttl_triage, True

    # 2. 标准 (A) 四板块症状导诊（未调用实时/隐私工具）
    if is_structured_triage_response(content):
        return "TRIAGE_GUIDE", ttl_triage, True

    # 3. 纯联网搜索降级结果（本地 RAG 未命中且非标准结构化导诊）：仅进 L1 精确缓存且短 TTL（默认 2h）
    if has_web_search:
        return "WEB_SEARCH", ttl_web, False

    # 4. (B) 模糊追问 / (E) 闲聊 / 其他不入缓存
    return None, 0, False


@dataclass
class CacheLookupResult:
    hit: bool
    layer: str | None = None  # "L1" | "L2"
    similarity: float | None = None
    category: str | None = None
    content: str = ""
    sources: list[dict[str, Any]] = field(default_factory=list)
    bypass_reason: str | None = None
    decision: GuardrailDecision | None = None
    query_embedding: list[float] | None = None


class TriageCacheService:
    """导诊两级缓存服务（L1 Redis + L2 Chroma）。"""

    def __init__(
        self,
        persist_dir: Path | str | None = None,
        collection_name: str = CACHE_COLLECTION_NAME,
        redis_client: Any = None,
        embed_query_fn: Callable[[str], Awaitable[list[float]]] | None = None,
        embedding_configured_fn: Callable[[], bool] | None = None,
        enabled: bool | None = None,
        semantic_threshold: float | None = None,
        ttl_guide: int | None = None,
        ttl_triage: int | None = None,
        ttl_web: int | None = None,
    ) -> None:
        self.persist_dir = Path(persist_dir) if persist_dir else DEFAULT_CHROMA_DIR
        self.collection_name = collection_name
        self._embed_query_fn = embed_query_fn or embed_query
        self._embedding_configured_fn = embedding_configured_fn or is_embedding_configured

        self.enabled = _env_bool("TRIAGE_CACHE_ENABLED", True) if enabled is None else enabled
        self.semantic_threshold = (
            _env_float("TRIAGE_CACHE_SEMANTIC_THRESHOLD", 0.93, 0.5, 1.0)
            if semantic_threshold is None
            else semantic_threshold
        )
        self.ttl_guide = (
            _env_int("TRIAGE_CACHE_TTL_GUIDE_SECONDS", 86400)
            if ttl_guide is None
            else ttl_guide
        )
        self.ttl_triage = (
            _env_int("TRIAGE_CACHE_TTL_TRIAGE_SECONDS", 43200)
            if ttl_triage is None
            else ttl_triage
        )
        self.ttl_web = (
            _env_int("TRIAGE_CACHE_TTL_WEB_SECONDS", 7200)
            if ttl_web is None
            else ttl_web
        )

        self._injected_redis = redis_client is not None
        self._redis: Any = redis_client
        self._redis_down_until: float = 0.0

        self._chroma_client: chromadb.ClientAPI | None = None
        self._chroma_collection = None
        self._write_lock: asyncio.Lock | None = None

        self._local_kb_version: int = 1
        self._local_stats: dict[str, int] = {
            "total_queries": 0,
            "l1_hits": 0,
            "l2_hits": 0,
            "misses": 0,
            "bypassed": 0,
            "writes": 0,
        }

    def _get_lock(self) -> asyncio.Lock:
        if self._write_lock is None:
            self._write_lock = asyncio.Lock()
        return self._write_lock

    # ---------- Redis 连接与降级 ----------

    async def _get_redis(self) -> Any | None:
        if self._injected_redis:
            return self._redis
        if time.monotonic() < self._redis_down_until:
            return None
        if self._redis is None:
            redis_url = (os.getenv("REDIS_URL") or "").strip()
            if redis_url:
                self._redis = Redis.from_url(
                    redis_url,
                    decode_responses=True,
                    socket_connect_timeout=1.5,
                    socket_timeout=1.5,
                )
            else:
                host = (os.getenv("REDIS_HOST") or "127.0.0.1").strip()
                port = _env_int("REDIS_PORT", 6379)
                password = os.getenv("REDIS_PASSWORD", "123321")
                db = _env_int("REDIS_DB", 0, min_val=0)
                self._redis = Redis(
                    host=host,
                    port=port,
                    password=password if password else None,
                    db=db,
                    decode_responses=True,
                    socket_connect_timeout=1.5,
                    socket_timeout=1.5,
                )
        return self._redis

    def _mark_redis_unavailable(self, action: str, exc: Exception) -> None:
        if not self._injected_redis:
            # 短暂熔断 15 秒，避免每次请求重复等待连接超时
            self._redis_down_until = time.monotonic() + 15.0
        logger.warning(f"[TriageCache] Redis {action} 失败，已自动降级: {exc}")

    async def close(self) -> None:
        if self._redis is not None and not self._injected_redis:
            try:
                await self._redis.aclose()
            except Exception:
                logger.debug("[TriageCache] 关闭 Redis 客户端异常（已忽略）", exc_info=True)
            finally:
                self._redis = None
        self._chroma_collection = None
        self._chroma_client = None

    # ---------- 知识库版本号与统计 ----------

    async def get_kb_version(self) -> int:
        redis = await self._get_redis()
        if redis is not None:
            try:
                val = await redis.get(f"{CACHE_KEY_PREFIX}:kb_version")
                if val is not None:
                    parsed = int(val)
                    if parsed > self._local_kb_version:
                        self._local_kb_version = parsed
                    return self._local_kb_version
                await redis.set(f"{CACHE_KEY_PREFIX}:kb_version", str(self._local_kb_version))
            except Exception as exc:
                self._mark_redis_unavailable("get_kb_version", exc)
        return self._local_kb_version

    async def _bump_kb_version(self) -> int:
        self._local_kb_version += 1
        redis = await self._get_redis()
        if redis is not None:
            try:
                new_ver = await redis.incr(f"{CACHE_KEY_PREFIX}:kb_version")
                self._local_kb_version = max(self._local_kb_version, int(new_ver))
                return self._local_kb_version
            except Exception as exc:
                self._mark_redis_unavailable("incr_kb_version", exc)
        return self._local_kb_version

    async def _incr_stat(self, field_name: str, amount: int = 1) -> None:
        self._local_stats[field_name] = self._local_stats.get(field_name, 0) + amount
        redis = await self._get_redis()
        if redis is not None:
            try:
                await redis.hincrby(f"{CACHE_KEY_PREFIX}:stats", field_name, amount)
            except Exception as exc:
                self._mark_redis_unavailable(f"hincrby({field_name})", exc)

    def _l1_key(self, kb_version: int, dept_hash: str, query_hash: str) -> str:
        return f"{CACHE_KEY_PREFIX}:l1:{CACHE_SCHEMA_VERSION}:{kb_version}:{dept_hash}:{query_hash}"

    # ---------- Chroma 同步辅助 ----------

    def _ensure_chroma_sync(self):
        if self._chroma_client is None:
            self.persist_dir.mkdir(parents=True, exist_ok=True)
            self._chroma_client = chromadb.PersistentClient(
                path=str(self.persist_dir),
                settings=Settings(anonymized_telemetry=False),
            )
        if self._chroma_collection is None:
            self._chroma_collection = self._chroma_client.get_or_create_collection(
                name=self.collection_name,
                metadata={"hnsw:space": "cosine"},
                embedding_function=None,
            )
        return self._chroma_collection

    def _chroma_query_sync(
        self,
        query_embedding: list[float],
        kb_version: int,
        dept_hash: str,
        n_results: int = 3,
    ) -> dict[str, Any]:
        col = self._ensure_chroma_sync()
        count = col.count()
        if count <= 0:
            return {"ids": [[]], "documents": [[]], "metadatas": [[]], "distances": [[]]}
        where = {
            "$and": [
                {"kb_version": int(kb_version)},
                {"dept_hash": str(dept_hash)},
                {"schema_version": CACHE_SCHEMA_VERSION},
            ]
        }
        return col.query(
            query_embeddings=[query_embedding],
            n_results=min(n_results, count),
            where=where,
            include=["documents", "metadatas", "distances"],
        )

    def _chroma_upsert_sync(
        self,
        entry_id: str,
        embedding: list[float],
        content: str,
        metadata: dict[str, Any],
    ) -> None:
        col = self._ensure_chroma_sync()
        col.upsert(
            ids=[entry_id],
            embeddings=[embedding],
            documents=[content],
            metadatas=[metadata],
        )

    def _chroma_clear_sync(self) -> int:
        col = self._ensure_chroma_sync()
        prev_count = col.count()
        assert self._chroma_client is not None
        try:
            self._chroma_client.delete_collection(name=self.collection_name)
        except Exception:
            pass
        self._chroma_collection = self._chroma_client.get_or_create_collection(
            name=self.collection_name,
            metadata={"hnsw:space": "cosine"},
            embedding_function=None,
        )
        return prev_count

    def _chroma_active_count_sync(self, kb_version: int) -> int:
        col = self._ensure_chroma_sync()
        if col.count() <= 0:
            return 0
        now = time.time()
        data = col.get(include=["metadatas"])
        active = 0
        for meta in data.get("metadatas") or []:
            if not isinstance(meta, dict):
                continue
            if int(meta.get("kb_version") or 0) != int(kb_version):
                continue
            if float(meta.get("expires_at") or 0.0) > now:
                active += 1
        return active

    # ---------- 核心查询：L1 Redis -> L2 Chroma ----------

    async def lookup(
        self,
        prompt: str,
        departments: list[dict[str, Any]] | None,
        *,
        is_first_turn: bool,
    ) -> CacheLookupResult:
        if not self.enabled:
            return CacheLookupResult(hit=False, bypass_reason="DISABLED")

        await self._incr_stat("total_queries")

        if not is_first_turn:
            await self._incr_stat("bypassed")
            return CacheLookupResult(hit=False, bypass_reason="MULTI_TURN")

        decision = evaluate_cache_eligibility(prompt)
        if not decision.cacheable:
            await self._incr_stat("bypassed")
            logger.info(
                f"[TriageCache] 安全护栏跳过缓存: reason={decision.bypass_reason}, len={len(prompt or '')}"
            )
            return CacheLookupResult(
                hit=False,
                bypass_reason=decision.bypass_reason,
                decision=decision,
            )

        dept_hash = compute_dept_hash(departments)
        kb_version = await self.get_kb_version()
        l1_key = self._l1_key(kb_version, dept_hash, decision.query_hash)
        now = time.time()

        # 1. L1 Redis 归一化精确命中
        redis = await self._get_redis()
        if redis is not None:
            try:
                raw_json = await redis.get(l1_key)
                if raw_json:
                    payload = json.loads(raw_json)
                    if float(payload.get("expires_at") or 0.0) > now and payload.get("content"):
                        await self._incr_stat("l1_hits")
                        logger.info(
                            f"[TriageCache] L1 精确命中: category={payload.get('category')}, "
                            f"kb_v={kb_version}, dept={dept_hash}"
                        )
                        return CacheLookupResult(
                            hit=True,
                            layer="L1",
                            similarity=1.0,
                            category=payload.get("category"),
                            content=str(payload["content"]),
                            sources=payload.get("sources") or [],
                            decision=decision,
                        )
            except Exception as exc:
                self._mark_redis_unavailable("get(l1)", exc)

        # 2. L2 Chroma 高阈值语义命中
        query_vec: list[float] | None = None
        if decision.allow_semantic and self._embedding_configured_fn():
            try:
                query_vec = await self._embed_query_fn(decision.normalized_query)
            except EmbeddingNotConfiguredError:
                query_vec = None
            except Exception as exc:
                logger.warning(f"[TriageCache] L2 语义向量化失败，降级透传 LLM: {exc}")
                query_vec = None

        if query_vec:
            try:
                raw = await asyncio.to_thread(
                    self._chroma_query_sync,
                    query_vec,
                    kb_version,
                    dept_hash,
                    3,
                )
                docs = (raw.get("documents") or [[]])[0]
                metas = (raw.get("metadatas") or [[]])[0]
                dists = (raw.get("distances") or [[]])[0]

                for content, meta, dist in zip(docs, metas, dists):
                    if not content or not isinstance(meta, dict):
                        continue
                    score = round(max(0.0, 1.0 - float(dist)), 4)
                    if score < self.semantic_threshold:
                        continue
                    expires_at = float(meta.get("expires_at") or 0.0)
                    if expires_at <= now:
                        continue

                    cached_cat = str(meta.get("category") or "")
                    if not is_semantic_candidate_safe(
                        decision=decision,
                        cached_category=cached_cat,
                        cached_drug_entities_csv=meta.get("drug_entities"),
                        cached_drug_actions_csv=meta.get("drug_actions"),
                    ):
                        logger.info(
                            f"[TriageCache] L2 候选被医疗实体护栏拦截: score={score}, cat={cached_cat}"
                        )
                        continue

                    sources: list[dict[str, Any]] = []
                    raw_sources = meta.get("sources_json")
                    if isinstance(raw_sources, str) and raw_sources.strip():
                        try:
                            parsed = json.loads(raw_sources)
                            if isinstance(parsed, list):
                                sources = parsed
                        except Exception:
                            sources = []

                    # 命中 L2 后回填 L1 Redis，加速同表达二次访问
                    remaining_ttl = int(expires_at - now)
                    if remaining_ttl > 5:
                        await self._write_l1(
                            l1_key=l1_key,
                            content=str(content),
                            sources=sources,
                            category=cached_cat,
                            ttl=remaining_ttl,
                            expires_at=expires_at,
                        )

                    await self._incr_stat("l2_hits")
                    logger.info(
                        f"[TriageCache] L2 语义命中: score={score}, category={cached_cat}, "
                        f"kb_v={kb_version}, dept={dept_hash}"
                    )
                    return CacheLookupResult(
                        hit=True,
                        layer="L2",
                        similarity=score,
                        category=cached_cat,
                        content=str(content),
                        sources=sources,
                        decision=decision,
                        query_embedding=query_vec,
                    )
            except Exception as exc:
                logger.warning(f"[TriageCache] L2 Chroma 检索异常，降级透传 LLM: {exc}")

        await self._incr_stat("misses")
        return CacheLookupResult(
            hit=False,
            decision=decision,
            query_embedding=query_vec,
        )

    # ---------- 核心写入：白名单校验 + 双写 L1 / L2 ----------

    async def _write_l1(
        self,
        l1_key: str,
        content: str,
        sources: list[dict[str, Any]],
        category: str,
        ttl: int,
        expires_at: float,
    ) -> None:
        redis = await self._get_redis()
        if redis is None:
            return
        payload = json.dumps(
            {
                "content": content,
                "sources": sources,
                "category": category,
                "expires_at": expires_at,
                "created_at": time.time(),
            },
            ensure_ascii=False,
        )
        try:
            await redis.set(l1_key, payload, ex=max(1, int(ttl)))
        except Exception as exc:
            self._mark_redis_unavailable("set(l1)", exc)

    async def store(
        self,
        prompt: str,
        content: str,
        sources: list[dict[str, Any]] | None,
        departments: list[dict[str, Any]] | None,
        tools_used: set[str] | None,
        *,
        decision: GuardrailDecision | None = None,
        query_embedding: list[float] | None = None,
    ) -> bool:
        if not self.enabled:
            return False

        eff_decision = decision or evaluate_cache_eligibility(prompt)
        category, ttl, allow_l2 = classify_cacheable_response(
            decision=eff_decision,
            content=content,
            sources=sources,
            tools_used=tools_used,
            ttl_guide=self.ttl_guide,
            ttl_triage=self.ttl_triage,
            ttl_web=self.ttl_web,
        )
        if not category or ttl <= 0:
            return False

        dept_hash = compute_dept_hash(departments)
        kb_version = await self.get_kb_version()
        l1_key = self._l1_key(kb_version, dept_hash, eff_decision.query_hash)
        now = time.time()
        expires_at = now + ttl
        clean_sources = sources or []

        await self._write_l1(
            l1_key=l1_key,
            content=content,
            sources=clean_sources,
            category=category,
            ttl=ttl,
            expires_at=expires_at,
        )

        if allow_l2 and eff_decision.allow_semantic and self._embedding_configured_fn():
            vec = query_embedding
            if not vec:
                try:
                    vec = await self._embed_query_fn(eff_decision.normalized_query)
                except Exception as exc:
                    logger.warning(f"[TriageCache] 写入 L2 向量化失败（L1 已保留）: {exc}")
                    vec = None

            if vec:
                entry_id = f"cache_{CACHE_SCHEMA_VERSION}_{kb_version}_{dept_hash}_{eff_decision.query_hash}"
                metadata = {
                    "schema_version": CACHE_SCHEMA_VERSION,
                    "kb_version": int(kb_version),
                    "dept_hash": dept_hash,
                    "category": category,
                    "normalized_query": eff_decision.normalized_query[:240],
                    "drug_entities": ",".join(eff_decision.drug_entities),
                    "drug_actions": ",".join(eff_decision.drug_actions),
                    "sources_json": json.dumps(clean_sources, ensure_ascii=False),
                    "created_at": now,
                    "expires_at": expires_at,
                }
                try:
                    async with self._get_lock():
                        await asyncio.to_thread(
                            self._chroma_upsert_sync,
                            entry_id,
                            vec,
                            content,
                            metadata,
                        )
                except Exception as exc:
                    logger.warning(f"[TriageCache] 写入 L2 Chroma 失败（L1 已保留）: {exc}")

        await self._incr_stat("writes")
        logger.info(
            f"[TriageCache] 写入缓存成功: category={category}, ttl={ttl}s, "
            f"allow_l2={allow_l2}, kb_v={kb_version}, dept={dept_hash}"
        )
        return True

    # ---------- 失效与运维监控 ----------

    async def _delete_redis_l1_keys(self) -> int:
        redis = await self._get_redis()
        if redis is None:
            return 0
        deleted = 0
        try:
            pattern = f"{CACHE_KEY_PREFIX}:l1:*"
            batch: list[str] = []
            async for key in redis.scan_iter(match=pattern, count=200):
                batch.append(key)
                if len(batch) >= 200:
                    deleted += int(await redis.delete(*batch))
                    batch.clear()
            if batch:
                deleted += int(await redis.delete(*batch))
        except Exception as exc:
            self._mark_redis_unavailable("scan_delete(l1)", exc)
        return deleted

    async def invalidate_all(self, reason: str = "manual") -> dict[str, Any]:
        """递增知识库版本号并清理旧 L1 Redis + L2 Chroma 缓存条目。"""
        new_version = await self._bump_kb_version()
        cleared_l1 = await self._delete_redis_l1_keys()
        cleared_l2 = 0
        try:
            async with self._get_lock():
                cleared_l2 = await asyncio.to_thread(self._chroma_clear_sync)
        except Exception as exc:
            logger.warning(f"[TriageCache] 清理 L2 Chroma 缓存失败: {exc}")

        logger.info(
            f"[TriageCache] 缓存已清空: reason={reason}, new_kb_version={new_version}, "
            f"cleared_l1={cleared_l1}, cleared_l2={cleared_l2}"
        )
        return {
            "reason": reason,
            "kb_version": new_version,
            "cleared_l1": cleared_l1,
            "cleared_l2": cleared_l2,
        }

    async def get_stats(self) -> dict[str, Any]:
        kb_version = await self.get_kb_version()
        redis_connected = False
        l1_entries = 0
        stats = dict(self._local_stats)

        redis = await self._get_redis()
        if redis is not None:
            try:
                await redis.ping()
                redis_connected = True
                raw_stats = await redis.hgetall(f"{CACHE_KEY_PREFIX}:stats")
                if raw_stats:
                    for k in stats:
                        if k in raw_stats:
                            stats[k] = int(raw_stats[k])
                pattern = f"{CACHE_KEY_PREFIX}:l1:{CACHE_SCHEMA_VERSION}:{kb_version}:*"
                async for _ in redis.scan_iter(match=pattern, count=200):
                    l1_entries += 1
            except Exception as exc:
                self._mark_redis_unavailable("get_stats", exc)

        l2_entries = 0
        try:
            l2_entries = await asyncio.to_thread(self._chroma_active_count_sync, kb_version)
        except Exception as exc:
            logger.warning(f"[TriageCache] 读取 L2 Chroma 统计失败: {exc}")

        total_hits = stats["l1_hits"] + stats["l2_hits"]
        total_queries = stats["total_queries"]
        cacheable_total = total_hits + stats["misses"]

        return {
            "enabled": self.enabled,
            "redis_connected": redis_connected,
            "embedding_configured": bool(self._embedding_configured_fn()),
            "semantic_threshold": self.semantic_threshold,
            "kb_version": kb_version,
            "l1_entries": l1_entries,
            "l2_entries": l2_entries,
            "total_queries": total_queries,
            "l1_hits": stats["l1_hits"],
            "l2_hits": stats["l2_hits"],
            "total_hits": total_hits,
            "misses": stats["misses"],
            "bypassed": stats["bypassed"],
            "writes": stats["writes"],
            "hit_rate": round(total_hits / total_queries, 4) if total_queries > 0 else 0.0,
            "cacheable_hit_rate": round(total_hits / cacheable_total, 4) if cacheable_total > 0 else 0.0,
            "ttl_guide_seconds": self.ttl_guide,
            "ttl_triage_seconds": self.ttl_triage,
            "ttl_web_seconds": self.ttl_web,
        }


_triage_cache: TriageCacheService | None = None


def get_triage_cache() -> TriageCacheService:
    global _triage_cache
    if _triage_cache is None:
        _triage_cache = TriageCacheService()
    return _triage_cache


async def close_triage_cache() -> None:
    global _triage_cache
    if _triage_cache is not None:
        await _triage_cache.close()
        _triage_cache = None
