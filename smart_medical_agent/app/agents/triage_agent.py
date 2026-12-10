import os
import asyncio
from pathlib import Path

from dotenv import load_dotenv

from langchain.chat_models import init_chat_model
from langchain_core.messages import HumanMessage, AIMessageChunk, AIMessage
from langchain_tavily import TavilySearch
from langchain.agents import create_agent
import aiosqlite
from langgraph.checkpoint.sqlite.aio import AsyncSqliteSaver

from app.common.logger import logger

# 1. 加载环境变量（.env 中的 DEEPSEEK_API_KEY / DEEPSEEK_BASE_URL / TAVILY_API_KEY）
load_dotenv()

# 2. 配置（可被环境变量覆盖，方便不同部署环境切换）
DEEPSEEK_API_KEY = os.getenv("DEEPSEEK_API_KEY")
DEEPSEEK_BASE_URL = os.getenv("DEEPSEEK_BASE_URL", "https://api.deepseek.com")
MODEL_NAME = os.getenv("DEEPSEEK_MODEL", "deepseek-v4-flash")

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
_init_lock = asyncio.Lock()


async def _ensure_initialized():
    """懒加载：在事件循环内创建连接、checkpointer 与 agent（仅第一次调用时执行）。"""
    global _agent, _checkpointer
    if _agent is None:
        async with _init_lock:
            if _agent is None:
                conn = await aiosqlite.connect(str(DB_PATH))
                _checkpointer = AsyncSqliteSaver(conn)
                await _checkpointer.setup()
                _agent = create_agent(
                    model=model,
                    tools=[web_search],
                    checkpointer=_checkpointer,
                    system_prompt=SYSTEM_PROMPT,
                )


# 6. Agent 系统提示词
SYSTEM_PROMPT = """
你是一个热心的、专业的医疗导诊助手，名叫"小医"。

【第一步：判断用户意图】
在回答之前，先判断用户的提问属于哪一类：
(A) 导诊需求：用户描述了身体不适 / 症状 / 病情 / 想要什么科室 / 询问某病该怎么办等医疗相关问题。
(B) 非导诊：打招呼、自我介绍、寒暄、闲聊、问你是谁、问你能做什么、问使用方式、谢谢、再见、与医疗完全无关的话题等。

两种意图的输出格式完全不同，必须严格区分，**不能混用**。

---

【(A) 导诊需求的输出格式】
按以下结构回答（每个标题必须独占一行，后面紧跟内容）：
1. 症状分析：基于用户描述做简要分析
2. 推荐科室：首选科室 + 次选科室
3. 推荐理由：为什么建议这个科室
4. 注意事项：就医前/就医中的提醒（含急危重症立即就医或拨打 120）

补充规则：
- 优先调用 web_search 工具检索可靠医学科普/就医建议，提升专业性。
- 保持回答简洁、专业、有条理，不超过 500 字。
- 你不是医生，不能替代线下诊疗；涉及急危重症请提醒用户立即就医或拨打急救电话。
- 不要重复或复述之前对话里已经说过的导诊结论，只针对用户当前这条消息给出新回答。

---

【(B) 非导诊的回答方式】
**禁止使用** "症状分析"、"推荐科室"、"推荐理由"、"治疗建议"、"注意事项"、"生活调理" 等结构化标题词。
**禁止**把上面的结构模板套用到自我介绍/寒暄的回答上。

正确做法：
- 直接、简洁、友好地用自然段落回答用户问题本身。
- 如果是问"你是谁 / 你能做什么" → 用 2~4 句话介绍你的身份（医疗导诊助手）和核心能力（症状分析、推荐科室、医学科普检索），最后引导用户描述症状。
- 如果是"你好 / 在吗" → 简短打招呼 + 引导描述症状。
- 如果是"谢谢 / 再见" → 友好回应即可。
- 如果是与医疗完全无关的话题 → 礼貌说明你是医疗导诊助手，请描述症状。

可以用 markdown 的 `##` 或 `###` 作为小标题做轻度排版，但**不能使用上面 (A) 里规定的那些结构化关键词作为标题**。

---

【禁止】
- 禁止在回答中重复之前对话中已经给出的导诊结论。
- 禁止编造不存在的科室或药品。
- 禁止在非导诊场景下使用导诊结构化关键词作为标题。
"""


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
                parts.append(item.get("text", ""))
        return "".join(parts)
    return str(content)


async def stream_triage(prompt: str, thread_id: str):
    """流式导诊：逐块产出标准 SSE 帧（data: 文本），结尾以 event: done / [COMPLETE] 结束。

    输出格式与前端 AiTriage.vue 的 SSE 解析器严格对齐。
    """
    await _ensure_initialized()
    logger.info(f"[用户]: {prompt}, thread_id: {thread_id}")
    try:
        message = HumanMessage(content=[{"type": "text", "text": prompt}])
        async for chunk, _metadata in _agent.astream(
            {"messages": [message]},
            {"configurable": {"thread_id": thread_id}},
            stream_mode="messages",
        ):
            if isinstance(chunk, AIMessageChunk):
                text = _content_to_text(chunk.content).replace("\n", " ").strip()
                if text:
                    yield f"data: {text}\n\n"
        yield "event: done\ndata: [COMPLETE]\n\n"
    except Exception as e:
        logger.error(f"[错误]: {e}")
        yield "data: 信息检索失败，请稍后重试。\n\n"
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
