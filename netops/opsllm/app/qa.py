from typing import List, Optional

from langchain_core.documents import Document

from . import corpus
from .cache import cache, key_for
from .chains import format_context, qa_chain, verify_citations
from .config import settings
from .retriever import ClauseRetriever
from .schemas import QaRequest, QaResponse, SourceItem

NO_RULE = "资料里没有相关规定。"
NO_KEY = "（未配置模型 key，以下为检索到的原文，按需人工判断）\n\n"


class QaService:
    def __init__(self) -> None:
        self.documents: List[Document] = corpus.load(settings.data_dir)
        self.retriever = ClauseRetriever(
            documents=self.documents, k=settings.top_k, min_score=settings.min_score
        )
        self.chain = qa_chain()

    @property
    def clause_count(self) -> int:
        return len(self.documents)

    def _search(self, question: str, top_k: Optional[int]) -> List[Document]:
        if top_k and top_k > 0:
            retriever = ClauseRetriever(
                documents=self.documents, k=min(top_k, 10), min_score=settings.min_score
            )
            return retriever.invoke(question)
        return self.retriever.invoke(question)

    @staticmethod
    def _sources(documents: List[Document]) -> List[SourceItem]:
        return [
            SourceItem(
                id=str(d.metadata.get("id", "")),
                doc=str(d.metadata.get("doc", "")),
                clause=str(d.metadata.get("clause", "")),
                text=d.page_content,
                score=float(d.metadata.get("score", 0.0)),
            )
            for d in documents
        ]

    @staticmethod
    def _extractive(documents: List[Document], prefix: str) -> str:
        body = "\n".join(
            "[S{0}]《{1}》{2}：{3}".format(
                i,
                d.metadata.get("doc", ""),
                d.metadata.get("clause", ""),
                d.page_content.replace("\n", " ")[:120],
            )
            for i, d in enumerate(documents, start=1)
        )
        return prefix + body

    def ask(self, req: QaRequest) -> QaResponse:
        cache_key = key_for("qa", {"q": req.question, "k": req.top_k, "m": settings.ai_model})
        cached = cache.get_json(cache_key)
        if cached:
            return QaResponse(**cached)

        documents = self._search(req.question, req.top_k)
        sources = self._sources(documents)
        if not documents:
            return QaResponse(answer=NO_RULE, sources=[], hit=False, mode="rule")
        if self.chain is None:
            return QaResponse(
                answer=self._extractive(documents, NO_KEY), sources=sources, hit=True, mode="mock"
            )
        try:
            answer = self.chain.invoke(
                {"context": format_context(documents), "question": req.question}
            ).strip()
        except Exception as exc:
            return QaResponse(
                answer=self._extractive(documents, "（模型调用失败：{0}）\n\n".format(exc)),
                sources=sources,
                hit=True,
                mode="mock",
            )
        result = QaResponse(
            answer=answer,
            sources=sources,
            hit=verify_citations(answer, len(documents)),
            mode="llm",
        )
        # 只缓存真模型答案：降级结果可能与临时故障相关，缓存反而会固化成错答案
        cache.set_json(cache_key, result.model_dump(), settings.cache_ttl)
        return result
