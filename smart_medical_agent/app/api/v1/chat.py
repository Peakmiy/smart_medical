from fastapi import APIRouter
from app.models.schemas import ChatRequest
from fastapi.responses import StreamingResponse
from app.agents.triage_agent import stream_triage, get_history, clear_history

router = APIRouter()


@router.post("/chat/stream")
async def chat_endpoint(request: ChatRequest):
    """流式导诊对话（标准 SSE：data: {"delta": "..."} / event: status / event: error ... 结尾 event: done / [COMPLETE]）。"""
    departments = [d.model_dump() for d in request.departments]
    return StreamingResponse(
        stream_triage(
            request.message,
            request.thread_id,
            departments=departments,
            patient_id=request.patient_id,
        ),
        media_type="text/event-stream",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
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
