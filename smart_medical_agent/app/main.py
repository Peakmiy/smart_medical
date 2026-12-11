from contextlib import asynccontextmanager

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from app.agents.triage_agent import close_resources
from app.api.v1 import chat
from app.common.logger import setup_logging

# 初始化日志配置
setup_logging()


@asynccontextmanager
async def lifespan(_app: FastAPI):
    yield
    await close_resources()


app = FastAPI(
    title="Smart Medical Agent API",
    description="智能导诊",
    version="0.1.0",
    lifespan=lifespan,
)

# 1. 配置跨域资源共享 (CORS)
# 插件开发中，由于请求来自浏览器扩展环境，必须正确配置 CORS
app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],  # 生产环境建议指定插件的 ID 或具体域名
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)

# 2.挂载路由
app.include_router(chat.router, prefix="/api/v1", tags=["对话"])





if __name__ == "__main__":
    import uvicorn
    # 启动命令：python -m app.main
    uvicorn.run("app.main:app", host="127.0.0.1", port=8001, reload=True)
