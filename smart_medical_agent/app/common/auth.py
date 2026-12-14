import hmac
import os

from dotenv import load_dotenv
from fastapi import Header, HTTPException, status

load_dotenv()

DEFAULT_INTERNAL_TOKEN = "smart-medical-internal-dev-token"


def get_expected_internal_token() -> str:
    return (os.getenv("AI_INTERNAL_TOKEN") or DEFAULT_INTERNAL_TOKEN).strip()


async def verify_internal_token(
    x_internal_token: str | None = Header(default=None, alias="X-Internal-Token"),
) -> None:
    """校验 Java 后端调用 Python Agent 时携带的内部服务密钥（常量时间比对，防计时攻击）。"""
    expected = get_expected_internal_token()
    actual = (x_internal_token or "").strip()
    if not expected or not actual:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="缺少内部服务鉴权凭证",
        )
    if not hmac.compare_digest(actual.encode("utf-8"), expected.encode("utf-8")):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="内部服务鉴权失败",
        )
