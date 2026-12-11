import json
import os
from typing import Any, TypedDict

import httpx
from dotenv import load_dotenv
from langchain.tools import ToolRuntime, tool

from app.common.logger import logger

load_dotenv()

BACKEND_BASE_URL = os.getenv("BACKEND_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
AI_INTERNAL_TOKEN = os.getenv("AI_INTERNAL_TOKEN", "smart-medical-internal-dev-token")

_http_client: httpx.AsyncClient | None = None


class TriageContext(TypedDict, total=False):
    departments: list[dict[str, Any]]
    patient_id: int | None


def _get_http_client() -> httpx.AsyncClient:
    global _http_client
    if _http_client is None or _http_client.is_closed:
        _http_client = httpx.AsyncClient(
            base_url=BACKEND_BASE_URL,
            timeout=httpx.Timeout(10.0, connect=3.0),
            headers={"X-Internal-Token": AI_INTERNAL_TOKEN},
        )
    return _http_client


async def close_http_client() -> None:
    global _http_client
    if _http_client is not None and not _http_client.is_closed:
        try:
            await _http_client.aclose()
        except Exception:
            logger.exception("关闭医院后端 HTTP 客户端失败")
        finally:
            _http_client = None


def _emit_status(runtime: ToolRuntime[TriageContext] | None, text: str) -> None:
    """通过 LangGraph custom stream 向前端实时推送工具执行状态提示。"""
    if runtime is None:
        return
    writer = getattr(runtime, "stream_writer", None)
    if callable(writer):
        try:
            writer({"status": text})
        except Exception:
            logger.debug("发送工具状态事件失败（已忽略）", exc_info=True)


async def _call_backend_get(path: str, params: dict[str, Any] | None = None) -> str:
    clean_params = {k: v for k, v in (params or {}).items() if v is not None and v != ""}
    client = _get_http_client()
    try:
        resp = await client.get(path, params=clean_params)
        if resp.status_code != 200:
            logger.warning(f"调用后端内部接口失败: GET {path} -> HTTP {resp.status_code}")
            return json.dumps(
                {"error": f"医院业务接口返回异常（HTTP {resp.status_code}），请稍后重试。"},
                ensure_ascii=False,
            )
        payload = resp.json()
        if isinstance(payload, dict) and payload.get("code") not in (None, 200):
            return json.dumps(
                {"error": payload.get("message") or "查询失败，请核对参数后重试。"},
                ensure_ascii=False,
            )
        data = payload.get("data") if isinstance(payload, dict) and "data" in payload else payload
        return json.dumps(data, ensure_ascii=False)
    except httpx.TimeoutException:
        logger.warning(f"调用后端内部接口超时: GET {path}")
        return json.dumps({"error": "医院系统查询超时，请稍后重试。"}, ensure_ascii=False)
    except Exception:
        logger.exception(f"调用后端内部接口异常: GET {path}")
        return json.dumps({"error": "暂无法连接医院挂号系统，请稍后重试。"}, ensure_ascii=False)


@tool
async def query_schedule_availability(
    runtime: ToolRuntime[TriageContext],
    date: str | None = None,
    end_date: str | None = None,
    dept_name: str | None = None,
    doctor_name: str | None = None,
    period: str | None = None,
) -> str:
    """查询本院实时排班与预约余号。

    参数说明：
    - date: 查询日期或起始日期，格式 YYYY-MM-DD（不传默认今天）。
    - end_date: 可选结束日期，格式 YYYY-MM-DD（查多天/本周时传入，最多 14 天）。
    - dept_name: 可选科室名称（如「消化内科」「呼吸内科」）；不传且不传 doctor_name 时返回全院各科室汇总余号，传入时返回该科室医生级排班明细。
    - doctor_name: 可选医生姓名（如「林浩」）；传入时返回该医生的排班明细。
    - period: 可选时段，仅支持「AM」（上午）或「PM」（下午）。
    """
    if dept_name:
        _emit_status(runtime, f"正在查询{dept_name}实时号源...")
    elif doctor_name:
        _emit_status(runtime, f"正在查询{doctor_name}医生的出诊排班...")
    else:
        _emit_status(runtime, "正在查询全院实时号源...")

    logger.info(
        f"[Tool:query_schedule_availability] date={date}, end_date={end_date}, "
        f"dept_name={dept_name}, doctor_name={doctor_name}, period={period}"
    )
    return await _call_backend_get(
        "/api/internal/ai/schedules/availability",
        {
            "date": date,
            "endDate": end_date,
            "deptName": dept_name,
            "doctorName": doctor_name,
            "period": period,
        },
    )


@tool
async def search_doctors(
    runtime: ToolRuntime[TriageContext],
    dept_name: str | None = None,
    keyword: str | None = None,
    limit: int = 8,
) -> str:
    """查询本院在诊医生的专长、职称、简介及未来 7 天可约号源概况。

    适用场景：患者询问擅长某种疾病/症状的医生、某科室有哪些专家、某位医生的专长或近期可预约时间。
    参数说明：
    - dept_name: 可选科室名称（如「消化内科」「神经内科」）。
    - keyword: 可选关键词，可填疾病/症状（如「胃食管反流」「失眠」「腰椎间盘突出」）、职称（如「主任医师」）或医生姓名。
    - limit: 返回数量上限，默认 8，最大 10。
    """
    if dept_name:
        _emit_status(runtime, f"正在查询{dept_name}医生专长...")
    elif keyword:
        _emit_status(runtime, f"正在检索擅长「{keyword}」的医生...")
    else:
        _emit_status(runtime, "正在查询院内医生专长信息...")

    logger.info(
        f"[Tool:search_doctors] dept_name={dept_name}, keyword={keyword}, limit={limit}"
    )
    return await _call_backend_get(
        "/api/internal/ai/doctors/search",
        {
            "deptName": dept_name,
            "keyword": keyword,
            "limit": min(max(limit, 1), 10),
        },
    )


@tool
async def get_my_appointments(
    runtime: ToolRuntime[TriageContext],
    status: str | None = None,
    date: str | None = None,
    upcoming_only: bool = False,
    limit: int = 10,
) -> str:
    """查询当前登录患者本人的预约挂号记录（系统已自动绑定当前登录患者身份，无需询问患者 ID 或手机号）。

    参数说明：
    - status: 可选状态过滤，如 UNPAID（待支付）、PAID（已支付待就诊）、IN_PROGRESS（就诊中）、COMPLETED（已完成）、CANCELLED（已取消），支持逗号分隔多个状态。
    - date: 可选指定就诊日期，格式 YYYY-MM-DD。
    - upcoming_only: 是否只看今天及以后的有效预约（自动排除已取消），默认 False。
    - limit: 返回条数上限，默认 10，最大 15。
    """
    ctx = runtime.context if runtime and isinstance(runtime.context, dict) else {}
    patient_id = ctx.get("patient_id")
    if patient_id is None:
        return json.dumps(
            {"error": "未能识别当前登录患者身份，请重新登录后再查询个人预约记录。"},
            ensure_ascii=False,
        )

    _emit_status(runtime, "正在查询您的个人预约记录...")
    logger.info(
        f"[Tool:get_my_appointments] patient_id={patient_id}, status={status}, "
        f"date={date}, upcoming_only={upcoming_only}, limit={limit}"
    )
    return await _call_backend_get(
        f"/api/internal/ai/patients/{patient_id}/appointments",
        {
            "status": status,
            "date": date,
            "upcomingOnly": str(bool(upcoming_only)).lower(),
            "limit": min(max(limit, 1), 15),
        },
    )
