from typing import List, Optional

from pydantic import BaseModel, Field


class ChatTurn(BaseModel):
    role: str = "user"
    content: str = Field(default="", max_length=2000)


class QaRequest(BaseModel):
    question: str = Field(min_length=1, max_length=500)
    top_k: Optional[int] = None
    history: List[ChatTurn] = Field(default_factory=list)


class SourceItem(BaseModel):
    id: str
    doc: str
    clause: str
    text: str
    score: float


class QaResponse(BaseModel):
    answer: str
    sources: List[SourceItem]
    hit: bool
    mode: str
    confidence: float = 0.0


class AlarmItem(BaseModel):
    alarmNo: str
    deviceCode: str
    deviceName: str = ""
    alarmType: str = ""
    alarmTypeName: str = ""
    alarmLevel: str = ""
    occurTime: str = ""


class LinkItem(BaseModel):
    aDeviceCode: str
    zDeviceCode: str
    mediaType: str = ""


class RcaRequest(BaseModel):
    alarms: List[AlarmItem]
    links: List[LinkItem] = []
    window_minutes: int = 5


class RcaResponse(BaseModel):
    rootCauseAlarmNo: Optional[str]
    rootCauseDevice: Optional[str]
    reason: str
    suggestion: str
    evidence: List[str]
    confidence: float
    mode: str


class InspectionSummaryRequest(BaseModel):
    facts: str = Field(min_length=1, max_length=4000)
    period_hours: int = 24


class InspectionSummaryResponse(BaseModel):
    summary: str
    mode: str


class KbDocSummary(BaseModel):
    name: str
    title: str
    clauses: int
    size: int
    updated_at: str


class KbDocDetail(KbDocSummary):
    content: str


class KbDocSaveRequest(BaseModel):
    content: str = Field(min_length=1, max_length=20000)