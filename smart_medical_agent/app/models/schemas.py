from typing import Optional
from pydantic import BaseModel, Field


class DepartmentInfo(BaseModel):
    name: str
    description: Optional[str] = None


class ChatRequest(BaseModel):
    message: str
    thread_id: str
    patient_id: Optional[int] = None
    patient_name: Optional[str] = None
    departments: list[DepartmentInfo] = Field(default_factory=list)


class KnowledgeUpsertRequest(BaseModel):
    doc_id: int
    title: str
    category: str
    content: str
    source: Optional[str] = None


class KnowledgeRebuildRequest(BaseModel):
    documents: list[KnowledgeUpsertRequest] = Field(default_factory=list)


class KnowledgeSearchTestRequest(BaseModel):
    query: str
    category: Optional[str] = None
    top_k: int = Field(default=4, ge=1, le=12)
    min_score: float = Field(default=0.35, ge=0.0, le=1.0)


class PdfParseRequest(BaseModel):
    filename: Optional[str] = None
    content_base64: str
