from contextlib import asynccontextmanager
from typing import List

from fastapi import FastAPI, HTTPException

from . import kb
from .cache import cache
from .config import settings
from .graph import build_graph
from .qa import QaService
from .rca import get_service
from .schemas import (
    InspectionSummaryRequest,
    InspectionSummaryResponse,
    KbDocDetail,
    KbDocSaveRequest,
    KbDocSummary,
    QaRequest,
    QaResponse,
    RcaRequest,
    RcaResponse,
)
from .summary import SummaryService

qa_service = QaService()
summary_service = SummaryService()


@asynccontextmanager
async def lifespan(app: FastAPI):
    build_graph()
    yield


app = FastAPI(title="netops opsllm", version="2.1.0", lifespan=lifespan)


@app.get("/health")
def health() -> dict:
    return {
        "status": "up",
        "clauses": qa_service.clause_count,
        "docs": len(kb.list_docs()),
        "llm": qa_service.chain is not None,
        "chat": qa_service.chat is not None,
        "model": settings.ai_model,
        "retrieval": "bm25",
        "rca_graph": ["select", "judge", "validate"],
        "safety": ["mask", "injection_guard"],
        "confidence": True,
        "kb_manage": True,
        "cache": cache.ping(),
    }


@app.post("/qa", response_model=QaResponse)
def qa(req: QaRequest) -> QaResponse:
    return qa_service.ask(req)


@app.post("/rca", response_model=RcaResponse)
def rca(req: RcaRequest) -> RcaResponse:
    return get_service().analyze(req)


@app.post("/inspection-summary", response_model=InspectionSummaryResponse)
def inspection_summary(req: InspectionSummaryRequest) -> InspectionSummaryResponse:
    summary, mode = summary_service.summarize(req.facts, req.period_hours)
    return InspectionSummaryResponse(summary=summary, mode=mode)


@app.get("/kb/documents", response_model=List[KbDocSummary])
def kb_list() -> List[KbDocSummary]:
    return kb.list_docs()


@app.get("/kb/documents/{name}", response_model=KbDocDetail)
def kb_detail(name: str) -> KbDocDetail:
    try:
        return kb.read_doc(name)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc


@app.put("/kb/documents/{name}", response_model=KbDocDetail)
def kb_save(name: str, req: KbDocSaveRequest) -> KbDocDetail:
    try:
        detail = kb.save_doc(name, req.content)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    qa_service.reload()
    return detail


@app.delete("/kb/documents/{name}")
def kb_delete(name: str) -> dict:
    try:
        kb.delete_doc(name)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail=str(exc)) from exc
    except FileNotFoundError as exc:
        raise HTTPException(status_code=404, detail=str(exc)) from exc
    clauses = qa_service.reload()
    return {"ok": True, "clauses": clauses}