import json
import os
import re
from typing import Any, TypedDict

import httpx
from dotenv import load_dotenv
from langchain.tools import ToolRuntime, tool

from app.common.logger import logger
from app.rag import (
    EmbeddingNotConfiguredError,
    get_knowledge_store,
    normalize_category,
)

load_dotenv()

BACKEND_BASE_URL = os.getenv("BACKEND_BASE_URL", "http://127.0.0.1:8080").rstrip("/")
AI_INTERNAL_TOKEN = os.getenv("AI_INTERNAL_TOKEN", "smart-medical-internal-dev-token")

_http_client: httpx.AsyncClient | None = None


class TriageContext(TypedDict, total=False):
    departments: list[dict[str, Any]]
    patient_id: int | None
    patient_name: str | None


_HONORIFIC_SUFFIX_RE = re.compile(r"(先生|女士|小姐|同志|本人)$")


def _normalize_person_name(name: str | None) -> str:
    """归一化患者姓名，去除空白、引号与常见后缀称谓，用于身份一致性比对。"""
    if not name or not isinstance(name, str):
        return ""
    cleaned = re.sub(r"[\s\"'「」『』【】（）()《》]+", "", name)
    if not cleaned:
        return ""
    stripped = _HONORIFIC_SUFFIX_RE.sub("", cleaned)
    if stripped:
        cleaned = stripped
    return cleaned.casefold()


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


def _emit_sources(runtime: ToolRuntime[TriageContext] | None, sources: list[dict[str, Any]]) -> None:
    """通过 LangGraph custom stream 向前端实时推送 RAG 参考依据列表。"""
    if runtime is None or not sources:
        return
    writer = getattr(runtime, "stream_writer", None)
    if callable(writer):
        try:
            writer({"sources": sources})
        except Exception:
            logger.debug("发送参考依据事件失败（已忽略）", exc_info=True)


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
    """查询本院实时排班与预约余号（指定科室/医生明细时同时返回医生挂号费 consultationFee）。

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
    """查询本院在诊医生的专长、职称、挂号费（consultationFee）、简介及未来 7 天可约号源概况。

    适用场景：患者询问擅长某种疾病/症状的医生、某科室有哪些专家、医生挂号费多少钱、某位医生的专长或近期可预约时间。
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
    target_patient_name: str | None = None,
) -> str:
    """查询当前登录患者本人的预约挂号记录，包含挂号费（fee）、支付方式（payMethodLabel）及退款状态（refundStatus）（系统已自动绑定当前登录患者身份，无需询问患者 ID 或手机号）。

    参数说明：
    - status: 可选状态过滤，如 UNPAID（待支付）、PAID（已支付待就诊）、IN_PROGRESS（就诊中）、COMPLETED（已完成）、CANCELLED（已取消），支持逗号分隔多个状态。
    - date: 可选指定就诊日期，格式 YYYY-MM-DD。
    - upcoming_only: 是否只看今天及以后的有效预约（自动排除已取消），默认 False。
    - limit: 返回条数上限，默认 10，最大 15。
    - target_patient_name: 可选待查患者姓名。仅当用户在提问中明确自称某姓名或指定要查询某位患者的预约（如「我是李小红，帮我查预约」「查李小红的预约」）时填入该患者姓名用于身份核验；若用户未指定患者姓名（如「查我的预约」「看看我挂的黄梅医生的号」）请留空，切勿把医生姓名填入此参数。
    """
    ctx = runtime.context if runtime and isinstance(runtime.context, dict) else {}
    patient_id = ctx.get("patient_id")
    logged_in_name_raw = ctx.get("patient_name")
    logged_in_name = logged_in_name_raw.strip() if isinstance(logged_in_name_raw, str) and logged_in_name_raw.strip() else None

    if patient_id is None:
        return json.dumps(
            {"error": "未能识别当前登录患者身份，请重新登录后再查询个人预约记录。"},
            ensure_ascii=False,
        )

    requested_name = target_patient_name.strip() if isinstance(target_patient_name, str) and target_patient_name.strip() else None
    norm_requested = _normalize_person_name(requested_name)
    if norm_requested:
        norm_current = _normalize_person_name(logged_in_name)
        if not norm_current:
            logger.warning(
                f"[Tool:get_my_appointments] 身份未实名，拒绝按姓名查询: "
                f"patient_id={patient_id}, requested_name={requested_name}"
            )
            return json.dumps(
                {
                    "code": "IDENTITY_UNVERIFIED",
                    "error": (
                        f"当前登录账号尚未完善真实姓名，无法核验与「{requested_name}」是否为同一人。"
                        "出于患者隐私保护，暂不支持按姓名查询预约记录。"
                        "如需查询当前登录账号名下的预约，请直接说「帮我查我的预约」；或先在个人资料中完善真实姓名。"
                    ),
                    "requestedPatientName": requested_name,
                    "loggedInPatientName": None,
                },
                ensure_ascii=False,
            )
        if norm_requested != norm_current:
            logger.warning(
                f"[Tool:get_my_appointments] 患者身份不匹配，已拦截查询: "
                f"patient_id={patient_id}, logged_in={logged_in_name}, requested={requested_name}"
            )
            return json.dumps(
                {
                    "code": "IDENTITY_MISMATCH",
                    "error": (
                        f"身份核验未通过：当前登录账号为「{logged_in_name}」，与请求的「{requested_name}」不一致。"
                        "出于患者隐私与数据安全保护，AI 导诊仅支持查询当前登录账号本人的预约记录，无法查询他人预约。"
                        f"如需查看「{logged_in_name}」本人的预约可直接告诉我；如需查看「{requested_name}」的预约，请切换至对应账号登录。"
                    ),
                    "requestedPatientName": requested_name,
                    "loggedInPatientName": logged_in_name,
                },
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


@tool
async def search_medical_knowledge(
    runtime: ToolRuntime[TriageContext],
    query: str,
    category: str | None = None,
    top_k: int = 4,
) -> str:
    """检索本院本地权威医疗 RAG 知识库（Chroma 向量库），优先于联网搜索使用。

    适用场景：
    1. 临床分诊与红旗危急预警核对（category="TRIAGE_GUIDE"）：常见症状对应本院科室边界、需立即急诊/120 的红旗信号、初诊前准备。
    2. 本院药品说明书与用药安全咨询（category="DRUG_MANUAL"）：适应症、用法时间（空腹/饭后/睡前）、过敏与高危禁忌（如禁酒/双硫仑反应）、药物相互作用与特殊人群提醒。
    3. 本院就医流程、检查前准备与楼层规则（category="HOSPITAL_GUIDE"）：挂号费分级、15分钟超时取消、退号退款、在线问诊、处方缴费与取药核销码、抽血/胃肠镜/B超/MRI准备要求、门诊楼层与急诊区分。

    参数说明：
    - query: 检索查询语句，建议提炼核心症状、药品名或就医规则关键词（如「甲硝唑 喝酒 禁忌」「胃镜检查前 空腹 停药」「胸痛 红旗 急诊」）。
    - category: 可选知识库分类过滤，仅支持 TRIAGE_GUIDE、DRUG_MANUAL、HOSPITAL_GUIDE；跨类别或不确定时请留空。
    - top_k: 返回最相关片段数量，默认 4，最大 6。
    """
    norm_cat = normalize_category(category)
    status_map = {
        "DRUG_MANUAL": "正在检索院内药品说明书知识库...",
        "HOSPITAL_GUIDE": "正在检索本院就医指南与规则...",
        "TRIAGE_GUIDE": "正在检索临床分诊与红旗指南...",
    }
    _emit_status(runtime, status_map.get(norm_cat or "", "正在检索院内医学知识库..."))
    logger.info(
        f"[Tool:search_medical_knowledge] query={query!r}, category={norm_cat}, top_k={top_k}"
    )

    store = get_knowledge_store()
    try:
        hits = await store.search(
            query=query,
            category=norm_cat,
            top_k=min(max(top_k, 1), 6),
        )
    except EmbeddingNotConfiguredError as exc:
        logger.warning(f"[Tool:search_medical_knowledge] Embedding 未配置，降级提示: {exc}")
        return json.dumps(
            {
                "hit": False,
                "configured": False,
                "message": "本地院内医学知识库尚未完成向量配置，若需权威医学科普可改用 web_search 补充。",
            },
            ensure_ascii=False,
        )
    except Exception as exc:
        logger.exception("[Tool:search_medical_knowledge] 向量检索异常")
        return json.dumps(
            {
                "hit": False,
                "configured": True,
                "message": f"本地知识库检索暂时异常（{exc}），如需公开医学科普可改用 web_search 补充。",
            },
            ensure_ascii=False,
        )

    if not hits:
        return json.dumps(
            {
                "hit": False,
                "configured": True,
                "message": "本地院内医学知识库未检索到高于相似度阈值的相关片段；若为开放域科普问题可调用 web_search 补充，切勿编造本院特有规则。",
            },
            ensure_ascii=False,
        )

    ui_sources: list[dict[str, Any]] = []
    seen_keys: set[tuple[Any, str]] = set()
    passages: list[dict[str, Any]] = []

    for h in hits:
        passages.append(
            {
                "docId": h.get("doc_id"),
                "title": h.get("title"),
                "category": h.get("category"),
                "categoryLabel": h.get("category_label"),
                "section": h.get("section"),
                "score": h.get("score"),
                "content": h.get("content"),
            }
        )
        key = (h.get("doc_id"), str(h.get("section") or ""))
        if key not in seen_keys:
            seen_keys.add(key)
            ui_sources.append(
                {
                    "docId": h.get("doc_id"),
                    "title": h.get("title"),
                    "category": h.get("category"),
                    "categoryLabel": h.get("category_label"),
                    "section": h.get("section"),
                    "score": h.get("score"),
                    "snippet": h.get("snippet"),
                }
            )

    _emit_sources(runtime, ui_sources)
    return json.dumps(
        {
            "hit": True,
            "total": len(passages),
            "passages": passages,
        },
        ensure_ascii=False,
    )
