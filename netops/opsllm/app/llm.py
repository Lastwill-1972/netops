from functools import lru_cache
from typing import Optional

from langchain_openai import ChatOpenAI

from .config import settings


@lru_cache(maxsize=1)
def get_model() -> Optional[ChatOpenAI]:
    """没有 key 时返回 None，调用方据此走 rule/mock 分支，而不是抛异常。"""
    if not settings.llm_enabled:
        return None
    return ChatOpenAI(
        model=settings.ai_model,
        api_key=settings.ai_api_key,
        base_url=settings.ai_base_url,
        temperature=settings.ai_temperature,
        timeout=settings.ai_timeout,
        max_retries=1,
    )
