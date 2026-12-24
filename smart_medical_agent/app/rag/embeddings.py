"""OpenAI 兼容 Embedding 客户端（默认适配阿里云百炼 DashScope text-embedding-v3）。"""

from __future__ import annotations

import os
from typing import Sequence

from dotenv import load_dotenv
from openai import AsyncOpenAI

from app.common.logger import logger

load_dotenv()

DEFAULT_EMBEDDING_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1"
DEFAULT_EMBEDDING_MODEL = "text-embedding-v3"
DEFAULT_EMBEDDING_BATCH_SIZE = 10

_client: AsyncOpenAI | None = None
_client_signature: tuple[str, str] | None = None


class EmbeddingNotConfiguredError(RuntimeError):
    """未配置有效的 EMBEDDING_API_KEY。"""


def get_embedding_config() -> dict[str, str | int]:
    api_key = (os.getenv("EMBEDDING_API_KEY") or "").strip()
    base_url = (os.getenv("EMBEDDING_BASE_URL") or DEFAULT_EMBEDDING_BASE_URL).strip()
    model = (os.getenv("EMBEDDING_MODEL") or DEFAULT_EMBEDDING_MODEL).strip()
    raw_batch = (os.getenv("EMBEDDING_BATCH_SIZE") or str(DEFAULT_EMBEDDING_BATCH_SIZE)).strip()
    try:
        batch_size = max(1, min(int(raw_batch), 64))
    except ValueError:
        batch_size = DEFAULT_EMBEDDING_BATCH_SIZE
    return {
        "api_key": api_key,
        "base_url": base_url,
        "model": model,
        "batch_size": batch_size,
    }


def is_embedding_configured() -> bool:
    api_key = str(get_embedding_config()["api_key"])
    return bool(api_key) and not api_key.startswith("your-")


def _get_client() -> tuple[AsyncOpenAI, str, int]:
    global _client, _client_signature
    cfg = get_embedding_config()
    api_key = str(cfg["api_key"])
    base_url = str(cfg["base_url"])
    model = str(cfg["model"])
    batch_size = int(cfg["batch_size"])

    if not is_embedding_configured():
        raise EmbeddingNotConfiguredError(
            "尚未配置 EMBEDDING_API_KEY，请在 smart_medical_agent/.env 中填写阿里云百炼 API Key。"
        )

    sig = (api_key, base_url)
    if _client is None or _client_signature != sig:
        _client = AsyncOpenAI(
            api_key=api_key,
            base_url=base_url,
            timeout=30.0,
            max_retries=2,
        )
        _client_signature = sig
    return _client, model, batch_size


async def close_embedding_client() -> None:
    global _client, _client_signature
    if _client is not None:
        try:
            await _client.close()
        except Exception:
            logger.exception("关闭 Embedding HTTP 客户端失败")
        finally:
            _client = None
            _client_signature = None


async def embed_texts(texts: Sequence[str]) -> list[list[float]]:
    """批量生成文本向量，自动按 DashScope 单批上限（默认 10 条）分批调用。"""
    cleaned = [str(t or "").strip() for t in texts]
    if not cleaned:
        return []

    client, model, batch_size = _get_client()
    vectors: list[list[float]] = []

    for start in range(0, len(cleaned), batch_size):
        batch = cleaned[start : start + batch_size]
        resp = await client.embeddings.create(model=model, input=batch)
        ordered = sorted(resp.data, key=lambda item: item.index)
        vectors.extend([list(item.embedding) for item in ordered])

    return vectors


async def embed_query(text: str) -> list[float]:
    """单条查询语句向量化。"""
    vectors = await embed_texts([text])
    return vectors[0] if vectors else []
