import re
from typing import List, Optional

from langchain_core.documents import Document
from langchain_core.output_parsers import JsonOutputParser, StrOutputParser
from langchain_core.runnables import Runnable
from langchain_openai import ChatOpenAI

from .llm import get_model
from .prompts import CHAT_PROMPT, QA_PROMPT, RCA_PROMPT

CITE_RE = re.compile(r"\[S(\d+)\]")


def format_context(documents: List[Document]) -> str:
    lines = [
        "[S{0}]《{1}》{2}：{3}".format(
            i,
            d.metadata.get("doc", ""),
            d.metadata.get("clause", ""),
            d.page_content.replace("\n", " "),
        )
        for i, d in enumerate(documents, start=1)
    ]
    return "\n".join(lines)


def verify_citations(answer: str, size: int) -> bool:
    """至少引用了 1 个片段，且编号都在本次上下文范围内。"""
    used = [int(n) for n in CITE_RE.findall(answer)]
    return bool(used) and all(1 <= n <= size for n in used)


def qa_chain() -> Optional[Runnable]:
    model: Optional[ChatOpenAI] = get_model()
    if model is None:
        return None
    return QA_PROMPT | model | StrOutputParser()


def chat_chain() -> Optional[Runnable]:
    """通用助手对话链：检索不到规程条款时兜底，不要求也不校验 [Sn] 引用。"""
    model: Optional[ChatOpenAI] = get_model()
    if model is None:
        return None
    return CHAT_PROMPT | model | StrOutputParser()


def rca_chain() -> Optional[Runnable]:
    model: Optional[ChatOpenAI] = get_model()
    if model is None:
        return None
    return RCA_PROMPT | model | JsonOutputParser()
