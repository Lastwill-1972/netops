from typing import List, Optional

from pydantic import BaseModel, Field


class QaRequest(BaseModel):
    question: str = Field(min_length=1, max_length=500)
    top_k: Optional[int] = None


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