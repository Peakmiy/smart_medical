from fastapi import APIRouter
from app.models.schemas import ChatRequest
from fastapi.responses import StreamingResponse
from app.agents.triage_agent import stream_triage, get_history, clear_history

router = APIRouter()


@router.post("/chat/stream")
async def chat_endpoint(request: ChatRequest):
    """流式导诊对话（标准 SSE：data: 文本块 ... 结尾 event: done / [COMPLETE]）。"""
    return StreamingResponse(
        stream_triage(request.message, request.thread_id),
        media_type="text/event-stream",
    )


@router.get("/chat/messages")
async def get_chat_messages(thread_id: str):
    """获取历史消息。"""
    return {"messages": await get_history(thread_id)}


@router.delete("/chat/messages")
async def clear_chat_messages(thread_id: str):
    """清空历史消息。"""
    await clear_history(thread_id)
    return {"success": True}
