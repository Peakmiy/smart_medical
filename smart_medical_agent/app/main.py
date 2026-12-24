import os
from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from app.agents.triage_agent import close_resources
from app.api.v1 import chat, knowledge
from app.common.logger import setup_logging

# 初始化日志配置
setup_logging()


@asynccontextmanager
async def lifespan(_app: FastAPI):
    yield
    await close_resources()


app = FastAPI(
    title="Smart Medical Agent API",
    description="智慧医疗智能导诊 Agent 服务（仅供业务后端内网调用）",
    version="0.1.0",
    lifespan=lifespan,
)

# 1. 收紧跨域配置：Agent 仅面向业务后端内网调用，禁止 allow_origins=["*"] 敞口
_raw_origins = os.getenv("ALLOWED_ORIGINS", "http://localhost:8080,http://127.0.0.1:8080")
_allowed_origins = [origin.strip() for origin in _raw_origins.split(",") if origin.strip()]
app.add_middleware(
    CORSMiddleware,
    allow_origins=_allowed_origins,
    allow_credentials=False,
    allow_methods=["GET", "POST", "DELETE", "OPTIONS"],
    allow_headers=["Content-Type", "X-Internal-Token"],
)

# 2. 健康检查与路由挂载
@app.get("/health", tags=["系统"])
async def health_check():
    return {"status": "ok"}


app.include_router(chat.router, prefix="/api/v1", tags=["对话"])
app.include_router(knowledge.router, prefix="/api/v1/knowledge", tags=["知识库"])





if __name__ == "__main__":
    import uvicorn
    # 启动命令：python -m app.main
    uvicorn.run("app.main:app", host="127.0.0.1", port=8001, reload=True)
