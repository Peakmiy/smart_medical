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
