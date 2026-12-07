import math
import re
from typing import List

from langchain_core.callbacks import CallbackManagerForRetrieverRun
from langchain_core.documents import Document
from langchain_core.retrievers import BaseRetriever
from pydantic import PrivateAttr

ASCII_RE = re.compile(r"[a-zA-Z0-9_]+")
CJK_RE = re.compile(r"[\u4e00-\u9fff]+")
STOPWORDS = {
    "的", "了", "是", "在", "和", "与", "或", "有", "无", "为", "对", "等", "可", "应", "须", "并",
    "the", "a", "an", "of", "to", "and", "or", "is", "are", "be",
}


def tokenize(text: str) -> List[str]:
    """ASCII 按词、中文按 bigram：不引第三方分词器，也要能吃「光功率」「SDH」这类混排。"""
    words = [w.lower() for w in ASCII_RE.findall(text)]
    for seg in CJK_RE.findall(text):
        if len(seg) == 1:
            words.append(seg)
        else:
            words.extend(seg[i : i + 2] for i in range(len(seg) - 1))
    return [w for w in words if w not in STOPWORDS]


class _Bm25:
    def __init__(self, documents: List[Document], k1: float = 1.5, b: float = 0.75) -> None:
        self.k1 = k1
        self.b = b
        self.tfs = [self._tf(tokenize(d.page_content)) for d in documents]
        self.lengths = [sum(tf.values()) for tf in self.tfs]
        self.df: dict[str, int] = {}
        for tf in self.tfs:
            for word in tf:
                self.df[word] = self.df.get(word, 0) + 1
        self.n = len(documents)
        self.avg_len = (sum(self.lengths) / self.n) if self.n else 0.0

    @staticmethod
    def _tf(words: List[str]) -> dict[str, int]:
        tf: dict[str, int] = {}
        for w in words:
            tf[w] = tf.get(w, 0) + 1
        return tf

    def search(self, query: str, k: int, min_score: float) -> List[tuple[int, float]]:
        if not self.n:
            return []
        qset = set(tokenize(query))
        if not qset:
            return []
        scored: List[tuple[float, int]] = []
        for i, tf in enumerate(self.tfs):
            if not (qset & tf.keys()):
                continue
            score = 0.0
            for word in qset:
                f = tf.get(word, 0)
                if not f:
                    continue
                idf = math.log(1 + (self.n - self.df[word] + 0.5) / (self.df[word] + 0.5))
                denom = f + self.k1 * (1 - self.b + self.b * self.lengths[i] / (self.avg_len or 1))
                score += idf * f * (self.k1 + 1) / denom
            if score > 0 and score >= min_score:
                scored.append((score, i))
        scored.sort(reverse=True)
        return [(i, round(s, 4)) for s, i in scored[:k]]


class ClauseRetriever(BaseRetriever):
    """BM25 包成 LangChain Retriever：下游链只认 invoke(query) -> List[Document]。"""

    documents: List[Document]
    k: int = 4
    min_score: float = 0.0

    _index: _Bm25 = PrivateAttr(default=None)

    def model_post_init(self, __context) -> None:
        self._index = _Bm25(self.documents)

    def _get_relevant_documents(
        self, query: str, *, run_manager: CallbackManagerForRetrieverRun | None = None
    ) -> List[Document]:
        hits = self._index.search(query, self.k, self.min_score)
        return [
            Document(
                page_content=self.documents[i].page_content,
                metadata={**self.documents[i].metadata, "score": score},
            )
            for i, score in hits
        ]
