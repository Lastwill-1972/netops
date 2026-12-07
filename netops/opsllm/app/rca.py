from functools import lru_cache

from .cache import cache, key_for
from .config import settings
from .graph import analyze
from .schemas import RcaRequest, RcaResponse


class RcaService:
    """LangGraph 三步图：select（规则候选）-> judge（模型）-> validate（校验回落）。"""

    @staticmethod
    def analyze(req: RcaRequest) -> RcaResponse:
        cache_key = key_for("rca", {"w": req.window_minutes, "a": [x.model_dump() for x in req.alarms],
                                    "l": [x.model_dump() for x in req.links]})
        cached = cache.get_json(cache_key)
        if cached:
            return RcaResponse(**cached)
        result = analyze(req)
        if result.mode == "llm":
            cache.set_json(cache_key, result.model_dump(), settings.cache_ttl)
        return result


@lru_cache(maxsize=1)
def get_service() -> RcaService:
    return RcaService()
