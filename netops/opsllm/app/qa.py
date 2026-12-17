from typing import List, Optional

from langchain_core.documents import Document

from . import corpus, safety
from .cache import cache, key_for
from .chains import chat_chain, format_context, qa_chain, verify_citations
from .config import settings
from .retriever import ClauseRetriever
from .schemas import ChatTurn, QaRequest, QaResponse, SourceItem

NO_RULE = "资料里没有相关规定。"
NO_KEY = "（未配置模型 key，以下为检索到的原文，按需人工判断）\n\n"
HISTORY_LIMIT = 12


class QaService:
    """规程问答 + 通用助手对话 + 输入安全：

    - 提示词注入检测命中 -> 不调模型，mode=guard 返回拦截话术；
    - 手机号/身份证/邮箱先脱敏，再进行检索与模型调用；
    - 检索命中条款 -> RAG 链（带 [Sn] 引用校验，mode=llm，置信度按检索得分估算）；
    - 检索没命中 -> 有模型 key 走通用对话链（mode=chat，无出处），没有 key 返回固定话术（mode=rule）。
    """

    def __init__(self) -> None:
        self.documents: List[Document] = corpus.load(settings.data_dir)
        self.retriever = ClauseRetriever(
            documents=self.documents, k=settings.top_k, min_score=settings.min_score
        )
        self.chain = qa_chain()
        self.chat = chat_chain()

    @property
    def clause_count(self) -> int:
        return len(self.documents)

    def reload(self) -> int:
        """知识库后台改完文件后热重载：重建检索器并清掉问答缓存。"""
        self.documents = corpus.load(settings.data_dir)
        self.retriever = ClauseRetriever(
            documents=self.documents, k=settings.top_k, min_score=settings.min_score
        )
        cache.clear_prefix("netops:llm:*")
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

    @staticmethod
    def _history_text(turns: List[dict]) -> str:
        lines: List[str] = []
        for turn in (turns or [])[-HISTORY_LIMIT:]:
            content = " ".join((turn.get("content") or "").split())
            if not content:
                continue
            who = "用户" if turn.get("role") == "user" else "助手"
            lines.append("{0}：{1}".format(who, content[:600]))
        return "\n".join(lines) if lines else "（无）"

    @staticmethod
    def _rag_confidence(sources: List[SourceItem], hit: bool) -> float:
        if not hit:
            return 0.35
        top = max((s.score for s in sources), default=0.0)
        return round(min(0.95, 0.55 + min(max(top, 0.0), 24.0) / 60.0), 2)

    def ask(self, req: QaRequest) -> QaResponse:
        history_in = req.history or []
        if safety.has_injection(req.question, history_in):
            return QaResponse(
                answer=safety.GUARD_ANSWER, sources=[], hit=False, mode=safety.GUARD_MODE, confidence=0.0
            )
        question, _ = safety.mask_sensitive(req.question.strip())
        history = safety.sanitize_turns(history_in)
        cache_key = key_for(
            "qa", {"q": question, "k": req.top_k, "m": settings.ai_model, "h": history}
        )
        cached = cache.get_json(cache_key)
        if cached:
            return QaResponse(**cached)

        documents = self._search(question, req.top_k)
        if not documents:
            return self._reply_without_clause(question, history, cache_key)

        sources = self._sources(documents)
        if self.chain is None:
            return QaResponse(
                answer=self._extractive(documents, NO_KEY),
                sources=sources,
                hit=True,
                mode="mock",
                confidence=0.3,
            )
        try:
            answer = self.chain.invoke(
                {"context": format_context(documents), "question": question}
            ).strip()
        except Exception as exc:
            return QaResponse(
                answer=self._extractive(documents, "（模型调用失败：{0}）\n\n".format(exc)),
                sources=sources,
                hit=True,
                mode="mock",
                confidence=0.2,
            )
        hit = verify_citations(answer, len(documents))
        result = QaResponse(
            answer=answer,
            sources=sources,
            hit=hit,
            mode="llm",
            confidence=self._rag_confidence(sources, hit),
        )
        # 只缓存真模型答案：降级结果可能与临时故障相关，缓存反而会固化成错答案
        cache.set_json(cache_key, result.model_dump(), settings.cache_ttl)
        return result

    def _reply_without_clause(self, question: str, history: List[dict], cache_key: str) -> QaResponse:
        """规程库里没检索到条款：有模型就走通用助手对话，没有模型仍如实说没有相关规定。"""
        if self.chat is None:
            return QaResponse(answer=NO_RULE, sources=[], hit=False, mode="rule", confidence=0.2)
        try:
            answer = self.chat.invoke(
                {
                    "context": "（未检索到相关条款）",
                    "history": self._history_text(history),
                    "question": question,
                }
            ).strip()
        except Exception as exc:
            return QaResponse(
                answer="（模型调用失败：{0}）请稍后重试。".format(exc),
                sources=[],
                hit=False,
                mode="mock",
                confidence=0.1,
            )
        result = QaResponse(answer=answer, sources=[], hit=False, mode="chat", confidence=0.5)
        cache.set_json(cache_key, result.model_dump(), settings.cache_ttl)
        return result