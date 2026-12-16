from contextlib import asynccontextmanager

from fastapi import FastAPI

from .cache import cache
from .config import settings
from .graph import build_graph
from .qa import QaService
from .rca import get_service
from .schemas import QaRequest, QaResponse, RcaRequest, RcaResponse

qa_service = QaService()


@asynccontextmanager
async def lifespan(app: FastAPI):
    build_graph()
    yield


app = FastAPI(title="netops opsllm", version="2.0.0", lifespan=lifespan)


@app.get("/health")
def health() -> dict:
    return {
        "status": "up",
        "clauses": qa_service.clause_count,
        "llm": qa_service.chain is not None,
        "chat": qa_service.chat is not None,
        "model": settings.ai_model,
        "retrieval": "bm25",
        "rca_graph": ["select", "judge", "validate"],
        "cache": cache.ping(),
    }


@app.post("/qa", response_model=QaResponse)
def qa(req: QaRequest) -> QaResponse:
    return qa_service.ask(req)


@app.post("/rca", response_model=RcaResponse)
def rca(req: RcaRequest) -> RcaResponse:
    return get_service().analyze(req)
