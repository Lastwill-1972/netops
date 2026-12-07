from functools import lru_cache
from typing import Dict, List, Optional, TypedDict

from langgraph.graph import END, START, StateGraph

from .chains import rca_chain
from .schemas import AlarmItem, LinkItem, RcaRequest, RcaResponse

LEVEL_WEIGHT = {"CRITICAL": 3.0, "MAJOR": 2.0, "MINOR": 1.0, "WARNING": 0.5}


class RcaState(TypedDict, total=False):
    request: RcaRequest
    candidates: List[str]
    rule: Dict
    model_out: Optional[Dict]
    result: RcaResponse


def _degree(links: List[LinkItem]) -> Dict[str, int]:
    degree: Dict[str, int] = {}
    for link in links:
        degree[link.aDeviceCode] = degree.get(link.aDeviceCode, 0) + 1
        degree[link.zDeviceCode] = degree.get(link.zDeviceCode, 0) + 1
    return degree


def rule_pick(alarms: List[AlarmItem], links: List[LinkItem]) -> Dict:
    """无模型时的兜底：级别权重 + 链路度数 + 最早发生，三条一起打分。"""
    degree = _degree(links)
    ordered = sorted(alarms, key=lambda a: a.occurTime or "")
    earliest = ordered[0].alarmNo
    scores: Dict[str, float] = {}
    for alarm in alarms:
        score = LEVEL_WEIGHT.get(alarm.alarmLevel, 1.0)
        score += 0.5 * degree.get(alarm.deviceCode, 0)
        if alarm.alarmNo == earliest:
            score += 1.0
        scores[alarm.alarmNo] = score
    best_no = max(scores, key=scores.get)
    best = next(a for a in alarms if a.alarmNo == best_no)
    return {
        "rootCauseAlarmNo": best_no,
        "rootCauseDevice": best.deviceCode,
        "reason": "{0}（{1}）为{2}告警，链路度数 {3}，在同窗 {4} 条告警中规则得分最高（{5:.1f}）。".format(
            best.deviceName or best.deviceCode,
            best.deviceCode,
            best.alarmLevel or "未知级别",
            degree.get(best.deviceCode, 0),
            len(alarms),
            scores[best_no],
        ),
        "suggestion": "按 {0} 的处置流程先确认本端光/电与上联状态，再核对同窗其它告警是否随之恢复。".format(
            best.alarmTypeName or best.alarmType or "该告警类型"
        ),
        "evidence": [
            "级别 {0} 权重 {1}".format(best.alarmLevel or "未知", LEVEL_WEIGHT.get(best.alarmLevel, 1.0)),
            "链路度数 {0}".format(degree.get(best.deviceCode, 0)),
            "发生时间 {0}{1}".format(best.occurTime or "未知", "（同窗最早）" if best_no == earliest else ""),
        ],
        "confidence": 0.6,
    }


def select_candidates(state: RcaState) -> Dict:
    """节点 1：规则先算出候选与兜底结论，模型只在这个范围内挑，不自由发挥。"""
    req = state["request"]
    rule = rule_pick(req.alarms, req.links)
    return {"rule": rule, "candidates": [a.alarmNo for a in req.alarms]}


def judge(state: RcaState) -> Dict:
    """节点 2：模型判断；任何异常都不抛出去，留给节点 3 回落到规则结论。"""
    req = state["request"]
    chain = rca_chain()
    if chain is None:
        return {"model_out": None}
    try:
        out = chain.invoke(
            {
                "window_minutes": req.window_minutes,
                "alarms": "\n".join(
                    "- {0} | {1}({2}) | {3}·{4} | {5}".format(
                        a.alarmNo,
                        a.deviceName or a.deviceCode,
                        a.deviceCode,
                        a.alarmTypeName or a.alarmType,
                        a.alarmLevel,
                        a.occurTime,
                    )
                    for a in req.alarms
                ),
                "links": "\n".join(
                    "- {0} -> {1} {2}".format(l.aDeviceCode, l.zDeviceCode, l.mediaType)
                    for l in req.links
                )
                or "（无链路数据）",
            }
        )
        return {"model_out": out if isinstance(out, dict) else None}
    except Exception:
        return {"model_out": None}


def validate(state: RcaState) -> Dict:
    """节点 3：模型结论必须落在候选里，否则用规则结论兜底，绝不返回不存在的告警号。"""
    req = state["request"]
    rule = state["rule"]
    out = state.get("model_out") or {}
    alarm_no = out.get("rootCauseAlarmNo")
    known = {a.alarmNo: a for a in req.alarms}
    if alarm_no not in known:
        return {
            "result": RcaResponse(
                rootCauseAlarmNo=rule["rootCauseAlarmNo"],
                rootCauseDevice=rule["rootCauseDevice"],
                reason=rule["reason"],
                suggestion=rule["suggestion"],
                evidence=rule["evidence"],
                confidence=float(rule["confidence"]),
                mode="rule",
            )
        }
    picked = known[alarm_no]
    evidence = [str(x) for x in (out.get("evidence") or [])][:6] or rule["evidence"]
    return {
        "result": RcaResponse(
            rootCauseAlarmNo=alarm_no,
            rootCauseDevice=picked.deviceCode,
            reason=str(out.get("reason") or rule["reason"]).strip(),
            suggestion=str(out.get("suggestion") or rule["suggestion"]).strip(),
            evidence=evidence,
            confidence=round(float(out.get("confidence") or rule["confidence"]), 2),
            mode="llm",
        )
    }


def _route(state: RcaState) -> str:
    if len(state["request"].alarms) < 2:
        return "validate"
    return "judge"


@lru_cache(maxsize=1)
def build_graph():
    graph = StateGraph(RcaState)
    graph.add_node("select", select_candidates)
    graph.add_node("judge", judge)
    graph.add_node("validate", validate)
    graph.add_edge(START, "select")
    graph.add_conditional_edges("select", _route, {"judge": "judge", "validate": "validate"})
    graph.add_edge("judge", "validate")
    graph.add_edge("validate", END)
    return graph.compile()


def analyze(req: RcaRequest) -> RcaResponse:
    if not req.alarms:
        return RcaResponse(
            rootCauseAlarmNo=None,
            rootCauseDevice=None,
            reason="时间窗内没有告警。",
            suggestion="无需处置。",
            evidence=[],
            confidence=0.0,
            mode="rule",
        )
    state = build_graph().invoke({"request": req})
    return state["result"]
