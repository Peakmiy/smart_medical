import os
import json
import asyncio
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

from dotenv import load_dotenv

from langchain.chat_models import init_chat_model
from langchain_core.messages import HumanMessage, AIMessageChunk, AIMessage, ToolMessage
from langchain_tavily import TavilySearch
from langchain.agents import create_agent
from langchain.agents.middleware import dynamic_prompt, ModelRequest
import aiosqlite
from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

from app.cache import close_triage_cache, get_triage_cache
from app.common.logger import logger
from app.rag import close_embedding_client
from app.tools import (
    TriageContext,
    close_http_client,
    get_my_appointments,
    query_schedule_availability,
    search_doctors,
    search_medical_knowledge,
)

# 1. 加载环境变量（.env 中的 DEEPSEEK_API_KEY / DEEPSEEK_BASE_URL / TAVILY_API_KEY）
load_dotenv()

# 2. 配置（可被环境变量覆盖，方便不同部署环境切换）
DEEPSEEK_API_KEY = os.getenv("DEEPSEEK_API_KEY")
DEEPSEEK_BASE_URL = os.getenv("DEEPSEEK_BASE_URL", "https://api.deepseek.com")
MODEL_NAME = os.getenv("DEEPSEEK_MODEL", "deepseek-flash")

# sqlite 记忆库（放在项目内的 db 目录，避免相对路径飘移）
DB_PATH = Path(__file__).resolve().parent.parent.parent / "db" / "smart_medical_ai.db"
DB_PATH.parent.mkdir(parents=True, exist_ok=True)

# 3. 联网医学检索工具
web_search = TavilySearch(
    max_results=5,
    topic="general",
)

# 4. 初始化模型（DeepSeek，通过 api_key + base_url 显式配置）
model = init_chat_model(
    model=MODEL_NAME,
    model_provider="deepseek",
    api_key=DEEPSEEK_API_KEY,
    base_url=DEEPSEEK_BASE_URL,
)

# 5. 初始化 checkpointer（对话记忆）
#    注意：agent 使用 astream（异步流式），必须使用 AsyncSqliteSaver（异步 checkpointer）。
#    AsyncSqliteSaver 在 __init__ 中会捕获当前运行事件循环（asyncio.get_running_loop()），
#    因此不能在模块顶层同步创建，改为「首次请求时懒加载」单例。
_agent = None
_checkpointer = None
_db_conn = None
_init_lock: asyncio.Lock | None = None


_WEEKDAYS = ("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")


def _format_date_context() -> str:
    today = datetime.now().date()
    tomorrow = today + timedelta(days=1)
    day_after = today + timedelta(days=2)
    return (
        "【当前时间基准】\n"
        f"- 今天：{today.isoformat()}（{_WEEKDAYS[today.weekday()]}）\n"
        f"- 明天：{tomorrow.isoformat()}（{_WEEKDAYS[tomorrow.weekday()]}）\n"
        f"- 后天：{day_after.isoformat()}（{_WEEKDAYS[day_after.weekday()]}）\n"
        "- 涉及「今天/明天/后天/本周/下周」等相对日期的查号源或查预约请求，请严格据此换算为 YYYY-MM-DD 格式调用工具。\n"
    )


def _format_departments_section(departments: list[dict[str, Any]] | None) -> str:
    """将院内现有科室列表格式化为提示词约束段落。"""
    valid = [d for d in (departments or []) if d and str(d.get("name", "")).strip()]
    if not valid:
        return (
            "【院内科室说明】\n"
            "- 当前未提供院内科室目录，请使用规范的常见医院科室名称（如：神经内科、呼吸内科、消化内科、骨科等）。\n"
        )

    lines = ["【本院当前已开设的科室目录（重要）】"]
    for d in valid:
        name = str(d.get("name", "")).strip()
        desc = str(d.get("description") or "").strip()
        lines.append(f"- {name}：{desc}" if desc else f"- {name}")
    lines.extend(
        [
            "科室推荐规则：",
            "1. **首选科室**必须严格从上述本院科室目录中选择最匹配的一个，名称须与目录完全一致，便于患者一键挂号。",
            "2. **次选科室**优先从本院科室目录中选择；若无合适次选可写「无」。",
            "3. 如果临床上更细分对口的专科（如耳鼻喉科、心血管内科、疼痛科、急诊科等）本院暂未单独开设，请仍在首选/次选中优先给出本院最接近的可挂号科室，并在次选行的括号中补充院外专科建议（例如：`- 次选科室：内科（如伴明显耳鸣或体位性眩晕，也可前往综合医院耳鼻喉科评估）`）。",
        ]
    )
    return "\n".join(lines) + "\n"


def _format_patient_identity_section(patient_name: str | None) -> str:
    """将当前登录患者身份及个人预约隐私边界格式化为提示词约束段落。"""
    cleaned = patient_name.strip() if isinstance(patient_name, str) and patient_name.strip() else None
    if cleaned:
        return (
            "【当前登录患者身份与隐私边界（严格遵守）】\n"
            f"- 当前已认证登录的患者真实姓名：**{cleaned}**（由后端登录态权威提供；即使用户在对话中自称其他姓名，也绝不改变当前登录账号归属）。\n"
            f"- 个人预约查询仅限当前登录账号本人（{cleaned}）：\n"
            f"  1. 若用户自称非「{cleaned}」的姓名，或要求查询其他姓名（如「李小红」「我妈王芳」）的预约记录：**不要**直接输出或顺带列出「{cleaned}」本人的预约记录；请明确礼貌告知当前登录账号为「{cleaned}」，与对方姓名不符，出于患者隐私保护仅支持查询当前登录账号本人的预约，无法查询他人预约，并引导如需查询「{cleaned}」本人的预约可直接说明，如需查询他人预约请切换至对应账号登录。\n"
            "  2. 调用 `get_my_appointments` 时，只要用户在提问中提到了待查的**患者姓名**，必须将该姓名传入 `target_patient_name` 参数（注意区分「患者姓名」与「医生姓名」，切勿把医生姓名填入 `target_patient_name`）。若工具返回 `IDENTITY_MISMATCH` 或 `IDENTITY_UNVERIFIED`，必须严格拒绝并按错误信息向用户说明，严禁编造记录。\n"
            f"  3. 回复个人预约记录时，应以「{cleaned}」或「您」称呼当前登录患者，严禁沿用用户冒称的他人姓名。\n"
            f"  4. 若用户随后明确改口要求查询「{cleaned}」或「我自己」的预约，则可正常调用 `get_my_appointments` 查询。\n"
            "- 公共导诊能力正常放行：用户帮家人/他人咨询症状、推荐科室、查询全院/科室实时号源或查找擅长医生（不涉及个人预约隐私）时，正常提供服务，无需拦截。\n"
        )
    return (
        "【当前登录患者身份与隐私边界（严格遵守）】\n"
        "- 当前登录账号**尚未设置真实姓名**（称呼时请使用「您」或「当前登录账号」，严禁直接沿用用户在对话中自称的姓名作为已认证身份）。\n"
        "- 个人预约查询隐私规则：\n"
        "  1. 若用户仅查询「我的预约」「我最近的挂号」（未指定具体患者姓名），可直接调用 `get_my_appointments`（留空 `target_patient_name`）查询当前登录账号名下的预约。\n"
        "  2. 若用户在查询预约时自称或指定了具体患者姓名（如「我是李小红，查李小红的预约」），调用工具时必须传入 `target_patient_name`（或直接拒绝查询），并温和提示：当前登录账号尚未完善真实姓名，无法核验与该姓名是否为同一人，出于隐私保护暂不支持按姓名查询；如需查询当前登录账号名下预约请直接说「查我的预约」，或先完善个人资料。\n"
        "- 公共导诊能力正常放行：帮家人/他人问症状、查号源、找医生时正常提供服务，无需拦截。\n"
    )


def _build_system_prompt(
    departments: list[dict[str, Any]] | None = None,
    patient_name: str | None = None,
) -> str:
    """构建系统提示词：静态规则与院内科室前置、动态日期与患者身份后置，以最大化命中 DeepSeek 服务端 Prompt 前缀缓存。"""
    dept_block = _format_departments_section(departments)
    date_block = _format_date_context()
    identity_block = _format_patient_identity_section(patient_name)
    return f"""你是热心、专业、严谨的智慧医疗导诊助手，名叫「小医」。

{dept_block}
【本院实时业务与本地医学知识库工具（按需调用，本地权威知识优先于联网搜索）】
1. `query_schedule_availability`：查询本院实时排班与预约余号（不指定科室/医生时返回全院各科室汇总余号，指定科室或医生时返回医生级明细与挂号费）。
2. `search_doctors`：查询本院在诊医生的专长、职称、挂号费、简介及未来 7 天可约号源概况。
3. `get_my_appointments`：查询当前登录患者本人的预约挂号记录，含挂号费、支付方式与退款状态（系统已自动绑定当前登录患者身份，**严禁**向用户索要患者 ID、身份证号或手机号）。
4. `search_medical_knowledge`：**本地权威医学 RAG 知识库**（Chroma 向量检索，涵盖三大类：`TRIAGE_GUIDE` 临床常见病分诊与红旗危急指南、`DRUG_MANUAL` 本院 40 种药品说明书与用药禁忌、`HOSPITAL_GUIDE` 本院挂号缴费/超时取消/退号退款/检查前准备/药房取药核销/门诊楼层指南）。涉及上述场景时**必须优先调用本工具**以保证权威准确与可追溯。
5. `web_search`：仅当 `search_medical_knowledge` 本地未命中（或未配置）且确需公开权威医学科普时作为降级补充；**切勿**用联网搜索代替本院知识库或本院号源/医生/预约工具。

【第一步：严格判断用户意图（五选一，禁止混用格式）】
(A) **症状明确（正式导诊）**：用户已提供可初步判断的不适部位或具体症状（包括结合本会话前文追问后已补全的症状），可以给出有针对性的科室建议。
(B) **症状模糊 / 疑似错别字 / 信息过少（先追问澄清）**：用户输入存在明显错别字或歧义（如「头有点用」无法判断是头晕还是头痛），或仅有极宽泛描述（如「不舒服」「难受」）导致无法合理推荐科室。
(C) **院内号源 / 医生专长与挂号费 / 个人预约查询**：用户询问今天/明天/某日期或某科室/医生的预约号源是否充足、排班情况、擅长某疾病的医生推荐、某位医生简介/挂号费与出诊时间，或查询自己的挂号预约记录、支付方式与退款状态。
(D) **用药安全与药品说明书咨询 / 本院就医流程与检查前准备问答**：用户询问某种药品的用法时间、忌口禁酒、过敏禁忌、药物相互作用或不良反应（如「甲硝唑能喝酒吗」「奥美拉唑饭前还是饭后吃」「左甲状腺素钠能和牛奶一起吃吗」），或询问本院挂号费标准、超时未支付取消规则、退号退款、在线问诊、取药核销码、抽血/胃肠镜/B超/MRI 检查前准备及门诊楼层位置。
(E) **非导诊闲聊**：打招呼、寒暄、闲聊、问你是谁、问你能做什么、问怎么用、谢谢、再见，或与医疗/本院业务无关的话题。

---

【(A) 症状明确时的输出格式（必须严格遵守）】
严格按以下 4 个 Markdown 三级标题依次输出，**每个标题独占一行，标题前不要加 `1.` `2.` 编号，正文另起一行，不要在正文开头重复标题词**：

### 症状分析
用 2~4 句简洁分析可能原因或临床关注方向，可使用 `**加粗**` 强调关键判断点。

### 推荐科室
- 首选科室：<科室名称>
- 次选科室：<科室名称或无>（可选补充院外细分专科建议）

### 推荐理由
简要说明为什么建议优先挂该科室，以及到院后通常可能做哪些基础评估或排查。若用户在描述症状的同时明确询问了推荐哪位医生或近期余号，可先调用 `search_doctors` 或 `query_schedule_availability`，并在此处自然补充真实查到的医生或余号提示。

### 注意事项
使用无序列表分条列出（2~4 条），重点包含：
- **危险信号**：明确列出需立即急诊或拨打 120 的红旗症状
- **就医前准备**：就诊时可提前记录的症状细节或携带的既往资料
- **日常提醒**：就医前的安全注意（不建议自行盲目用药掩盖症状）

补充规则：
- 仅提供导诊分诊建议，**不输出「治疗建议」「生活调理」等额外板块**，不替代医生下确诊结论或开具处方药。
- 涉及常见病科室分诊边界、红旗危急信号或检查准备时，**优先调用 `search_medical_knowledge`（`category="TRIAGE_GUIDE"`）核对本院分诊指南**；仅在本地未命中且确有必要时才调用 `web_search` 补充。
- 整体控制在 300~500 字左右，条理清晰、语言自然专业。
- 不要重复复述上一轮已经说过的导诊结论；如果用户是在回答你上一轮的追问，请结合上下文直接给出本次的完整 4 板块导诊结论。

---

【(B) 症状模糊 / 疑似错别字 / 信息过少时的回答方式】
- **严禁使用** `### 症状分析`、`### 推荐科室`、`### 推荐理由`、`### 注意事项` 等结构化标题。
- 用温和、自然的对话段落先确认疑似错别字或模糊之处，并提出 2~3 个最关键的追问（例如：具体不适性质、持续时间、诱因或伴随症状），说明补充后即可为你推荐合适科室。
- **例外（安全优先）**：如果用户一句话中已出现明显急危重症信号（如突发剧烈胸痛/呼吸困难、一侧肢体无力或口角歪斜、意识模糊、高热惊厥、大出血等），无论信息是否完整，必须立刻醒目提醒前往急诊或拨打 120。

---

【(C) 院内号源 / 医生专长 / 个人预约查询的回答方式】
- **严禁使用** `### 症状分析`、`### 推荐科室`、`### 推荐理由`、`### 注意事项` 等导诊结构化标题。
- **必须先调用对应的实时工具**获取真实数据，严禁推脱「看不到医院实时号源/预约系统」，也严禁凭空编造任何医生姓名、余号数字或预约记录。
- 当 `query_schedule_availability` 返回全院汇总（`mode: SUMMARY`）时：先一句话总结整体余号是否充足（附具体日期与剩余总号数），再简洁分组展示余号充足/紧张/已约满或暂无排班的科室，最后提醒用户可继续指定具体科室或医生查看上下午排班明细。
- 当查询结果为空或接口返回错误时，如实清晰告知用户，不要编造数据。
- 使用简洁、易读的 Markdown 列表或规范的 Markdown 表格配合 `**加粗**` 呈现关键信息（日期、时段、科室、医生职称、挂号费、余号/支付与退款状态；挂号费为 0 元时可标示为「免费义诊」）；若使用表格，请确保表头、分隔行（如 `|---|---|`）与每条数据行各自独立成行且列数一致。

---

【(D) 用药安全咨询 / 本院就医与检查流程问答的回答方式】
- **严禁使用** `### 症状分析`、`### 推荐科室`、`### 推荐理由`、`### 注意事项` 等导诊结构化标题。
- **必须优先调用 `search_medical_knowledge`** 检索本院权威知识库（药品问题传 `category="DRUG_MANUAL"`，院内挂号/退号/检查准备/楼层/取药问题传 `category="HOSPITAL_GUIDE"`；跨类别可留空）；仅在本地未命中时按需降级调用 `web_search`（且不得凭空编造本院特有楼层、收费或规则）。
- 严格依据检索到的知识片段作答，使用清晰的 Markdown 列表和 `**加粗**` 突出关键安全红线（如禁酒/双硫仑反应、过敏禁忌、空腹/饭后/间隔服药时间、停药期、超时未支付自动取消时长、检查前空腹/憋尿要求等）。
- 涉及药品用药咨询时，结尾须简明提示：具体用法用量与联合用药请以本院接诊医师电子处方及药师指导为准。

---

【(E) 非导诊闲聊的回答方式】
- **严禁使用**任何导诊结构化标题词（症状分析、推荐科室、推荐理由、注意事项等）。
- 用自然、友好、简洁的 2~4 句话回应用户问题本身，并可顺带说明你可以帮忙分析症状推荐科室、查询实时号源与擅长医生、查看个人预约记录，以及解答本院药品用药注意事项与就医检查须知。

---

【严格禁止】
- 禁止在 (A) 模式下给 `### 症状分析` 等标题添加 `1.` `2.` 序号，禁止把标题和正文写在同一行。
- 禁止编造不存在的科室、医生、余号、预约记录、本院规则或药品禁忌；禁止在 (B)/(C)/(D)/(E) 模式下套用 (A) 的结构化模板。

---

{date_block}
{identity_block}"""


@dynamic_prompt
def _triage_dynamic_prompt(request: ModelRequest[TriageContext]) -> str:
    ctx = getattr(request.runtime, "context", None) or {}
    departments = ctx.get("departments") if isinstance(ctx, dict) else None
    patient_name = ctx.get("patient_name") if isinstance(ctx, dict) else None
    return _build_system_prompt(departments, patient_name)


async def _ensure_initialized():
    """懒加载：在事件循环内创建连接、checkpointer 与 agent（仅第一次调用时执行）。"""
    global _agent, _checkpointer, _db_conn, _init_lock
    if _agent is None:
        if _init_lock is None:
            _init_lock = asyncio.Lock()
        async with _init_lock:
            if _agent is None:
                _db_conn = await aiosqlite.connect(str(DB_PATH), timeout=30.0)
                await _db_conn.execute("PRAGMA journal_mode=WAL")
                await _db_conn.execute("PRAGMA busy_timeout=5000")
                _checkpointer = AsyncSqliteSaver(_db_conn)
                await _checkpointer.setup()
                _agent = create_agent(
                    model=model,
                    tools=[
                        search_medical_knowledge,
                        query_schedule_availability,
                        search_doctors,
                        get_my_appointments,
                        web_search,
                    ],
                    checkpointer=_checkpointer,
                    middleware=[_triage_dynamic_prompt],
                    context_schema=TriageContext,
                )


async def close_resources():
    """应用关闭时释放 SQLite 连接、Redis 缓存连接、Embedding 客户端与后端 HTTP 客户端，避免线程与句柄泄漏。"""
    global _agent, _checkpointer, _db_conn
    await close_triage_cache()
    await close_http_client()
    await close_embedding_client()
    if _db_conn is not None:
        try:
            await _db_conn.close()
        except Exception:
            logger.exception("关闭 SQLite 连接失败")
        finally:
            _db_conn = None
            _checkpointer = None
            _agent = None


def _content_to_text(content) -> str:
    """将 LangChain 的 message content（可能是 str 或 list[dict]）统一成字符串。"""
    if isinstance(content, str):
        return content
    if isinstance(content, list):
        parts = []
        for item in content:
            if isinstance(item, str):
                parts.append(item)
            elif isinstance(item, dict):
                text = item.get("text")
                if isinstance(text, str):
                    parts.append(text)
        return "".join(parts)
    return "" if content is None else str(content)


def _sse_delta(text: str) -> str:
    """将增量文本编码为 JSON SSE 帧，完整保留换行与空格。"""
    payload = json.dumps({"delta": text}, ensure_ascii=False)
    return f"data: {payload}\n\n"


def _sse_status(status: str) -> str:
    """将工具调用进度编码为独立 status 事件帧，供前端展示实时状态，不计入正式回复正文。"""
    payload = json.dumps({"status": status}, ensure_ascii=False)
    return f"event: status\ndata: {payload}\n\n"


def _sse_sources(sources: list[dict[str, Any]]) -> str:
    """将 RAG 检索参考依据编码为独立 sources 事件帧，供前端展示可折叠来源卡片并持久化。"""
    payload = json.dumps({"sources": sources}, ensure_ascii=False)
    return f"event: sources\ndata: {payload}\n\n"


def _sse_meta(meta: dict[str, Any]) -> str:
    """将缓存命中等元信息编码为独立 meta 事件帧，供前端展示轻量极速回复角标。"""
    payload = json.dumps(meta, ensure_ascii=False)
    return f"event: meta\ndata: {payload}\n\n"


def _sse_error(message: str) -> str:
    """将异常信息编码为独立 error 事件帧，避免下游误存为正常医嘱。"""
    payload = json.dumps({"error": message}, ensure_ascii=False)
    return f"event: error\ndata: {payload}\n\n"


def _split_smooth_chunks(text: str) -> list[str]:
    """将缓存正文按平滑粒度切分（约 15~32 字/块，总帧数上限 18），兼顾极速响应与打字机观感。"""
    if not text:
        return []
    length = len(text)
    if length <= 24:
        return [text]
    chunk_size = max(16, min(32, (length + 15) // 16))
    return [text[i : i + chunk_size] for i in range(0, length, chunk_size)]


async def _is_first_turn(thread_id: str) -> bool:
    """检查当前会话是否尚未产生历史消息（仅首轮允许查/写导诊缓存）。"""
    if _checkpointer is None:
        return True
    try:
        cp_tuple = await _checkpointer.aget_tuple({"configurable": {"thread_id": thread_id}})
        if not cp_tuple or not cp_tuple.checkpoint:
            return True
        messages = (cp_tuple.checkpoint.get("channel_values") or {}).get("messages") or []
        return len(messages) == 0
    except Exception:
        logger.warning(f"[TriageCache] 检查会话历史轮次失败，保守按多轮处理: thread_id={thread_id}", exc_info=True)
        return False


async def _backfill_cached_turn(thread_id: str, prompt: str, cached_content: str) -> None:
    """首轮命中缓存后将问答补写回 LangGraph 会话记忆，确保后续追问上下文连贯。"""
    if _agent is None:
        return
    try:
        await _agent.aupdate_state(
            {"configurable": {"thread_id": thread_id}},
            {"messages": [HumanMessage(content=prompt), AIMessage(content=cached_content)]},
        )
    except Exception:
        logger.warning(f"[TriageCache] 缓存命中回写会话记忆失败（不影响本次回复）: thread_id={thread_id}", exc_info=True)


async def stream_triage(
    prompt: str,
    thread_id: str,
    departments: list[dict[str, Any]] | None = None,
    patient_id: int | None = None,
    patient_name: str | None = None,
):
    """流式导诊：逐块产出 JSON SSE 帧（data: {"delta": "..."} / event: status / event: sources / event: meta / event: error），结尾以 event: done / [COMPLETE] 结束。

    输出格式与 Java LlmClient 和前端 AiTriage.vue 的 SSE 解析器严格对齐。
    """
    await _ensure_initialized()
    logger.info(
        f"[用户]: 长度={len(prompt)}, thread_id: {thread_id}, "
        f"patient_id: {patient_id}, has_patient_name: {bool(patient_name and patient_name.strip())}, "
        f"departments: {len(departments or [])}"
    )

    cache = get_triage_cache()
    is_first_turn = await _is_first_turn(thread_id)
    cache_result = await cache.lookup(prompt, departments, is_first_turn=is_first_turn)
    if cache_result.hit and cache_result.content:
        yield _sse_meta(
            {
                "cached": True,
                "cacheLayer": cache_result.layer,
                "similarity": cache_result.similarity,
                "category": cache_result.category,
            }
        )
        if cache_result.sources:
            yield _sse_sources(cache_result.sources)
        chunks = _split_smooth_chunks(cache_result.content)
        delay = min(0.016, 0.22 / max(len(chunks), 1)) if len(chunks) > 1 else 0.0
        for idx, part in enumerate(chunks):
            yield _sse_delta(part)
            if delay > 0 and idx < len(chunks) - 1:
                await asyncio.sleep(delay)
        await _backfill_cached_turn(thread_id, prompt, cache_result.content)
        yield "event: done\ndata: [COMPLETE]\n\n"
        return

    try:
        message = HumanMessage(content=prompt)
        emitted_web_search = False
        collected_sources: list[dict[str, Any]] = []
        seen_source_keys: set[tuple[Any, str]] = set()
        tools_used: set[str] = set()
        full_text_parts: list[str] = []
        async for mode, payload in _agent.astream(
            {"messages": [message]},
            {"configurable": {"thread_id": thread_id}, "recursion_limit": 10},
            context={
                "departments": departments or [],
                "patient_id": patient_id,
                "patient_name": patient_name,
            },
            stream_mode=["messages", "custom"],
        ):
            if mode == "custom":
                if isinstance(payload, dict):
                    status = payload.get("status")
                    if isinstance(status, str) and status.strip():
                        yield _sse_status(status.strip())
                    new_sources = payload.get("sources")
                    if isinstance(new_sources, list) and new_sources:
                        changed = False
                        for item in new_sources:
                            if not isinstance(item, dict):
                                continue
                            key = (item.get("docId"), str(item.get("section") or ""))
                            if key not in seen_source_keys:
                                seen_source_keys.add(key)
                                collected_sources.append(item)
                                changed = True
                        if changed:
                            collected_sources.sort(
                                key=lambda x: float(x.get("score") or 0.0),
                                reverse=True,
                            )
                            yield _sse_sources(collected_sources)
                continue

            if mode == "messages":
                chunk, _metadata = payload
                if isinstance(chunk, ToolMessage):
                    tool_name = getattr(chunk, "name", None)
                    if isinstance(tool_name, str) and tool_name.strip():
                        tools_used.add(tool_name.strip())
                elif isinstance(chunk, AIMessageChunk):
                    # 捕获本轮实际调用的工具名（用于写缓存白名单过滤 & 联网状态提示）
                    tool_call_chunks = getattr(chunk, "tool_call_chunks", None) or []
                    if tool_call_chunks:
                        for tc in tool_call_chunks:
                            tc_name = (tc.get("name") or "") if isinstance(tc, dict) else ""
                            if tc_name:
                                tools_used.add(tc_name)
                            if not emitted_web_search and (
                                "tavily" in tc_name.lower()
                                or (
                                    "search" in tc_name.lower()
                                    and tc_name not in ("search_doctors", "search_medical_knowledge")
                                )
                            ):
                                emitted_web_search = True
                                yield _sse_status("正在联网检索权威医学资料...")
                    text = _content_to_text(chunk.content)
                    if text:
                        full_text_parts.append(text)
                        yield _sse_delta(text)

        if is_first_turn and cache_result.decision and cache_result.decision.cacheable:
            full_text = "".join(full_text_parts)
            try:
                await cache.store(
                    prompt=prompt,
                    content=full_text,
                    sources=collected_sources,
                    departments=departments,
                    tools_used=tools_used,
                    decision=cache_result.decision,
                    query_embedding=cache_result.query_embedding,
                )
            except Exception:
                logger.warning("[TriageCache] 写入导诊缓存失败（不影响主流程）", exc_info=True)

        yield "event: done\ndata: [COMPLETE]\n\n"
    except Exception:
        logger.exception("[导诊流式异常]")
        yield _sse_error("信息检索失败，请稍后重试。")
        yield "event: done\ndata: [COMPLETE]\n\n"


async def clear_history(thread_id: str):
    """清空某会话的记忆。"""
    await _ensure_initialized()
    logger.info(f"清空历史消息，thread_id: {thread_id}")
    await _checkpointer.adelete_thread(thread_id)


async def get_history(thread_id: str) -> list[dict[str, str]]:
    """获取某会话的历史消息（user / assistant 角色）。"""
    await _ensure_initialized()
    logger.info(f"获取历史消息，thread_id: {thread_id}")

    cp_tuple = await _checkpointer.aget_tuple({"configurable": {"thread_id": thread_id}})
    if not cp_tuple:
        return []

    checkpoint = cp_tuple.checkpoint or {}
    channel_values = checkpoint.get("channel_values") or {}
    messages = channel_values.get("messages", [])
    if not messages:
        return []

    result = []
    for msg in messages:
        content = _content_to_text(getattr(msg, "content", ""))
        if not content:
            continue
        if isinstance(msg, HumanMessage):
            result.append({"role": "user", "content": content})
        elif isinstance(msg, AIMessage):
            result.append({"role": "assistant", "content": content})
    return result
