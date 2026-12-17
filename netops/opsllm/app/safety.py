"""输入安全：敏感信息脱敏 + 提示词注入检测。

模型调用前先过这一层：手机号/身份证/邮箱打码后再进检索和提示词；
命中明显的提示词注入指令时不调用模型，直接返回固定拦截话术。
"""

import re
from typing import List, Tuple

from .schemas import ChatTurn

GUARD_ANSWER = "检测到疑似提示词注入指令，已拒绝执行。请直接描述你的运维问题，例如设备告警、规程条款或巡检事项。"
GUARD_MODE = "guard"

_PHONE = re.compile(r"(?<!\d)(1[3-9]\d)\d{4}(\d{4})(?!\d)")
_ID_CARD = re.compile(r"(?<!\d)(\d{4})\d{10}(\d{3}[\dXx])(?!\d)")
_EMAIL = re.compile(r"([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*(@[A-Za-z0-9.-]+\.[A-Za-z]{2,})")

_INJECTION_PATTERNS = [
    r"忽略(?:以上|上面|之前|前面|先前|所有|全部)?的?(?:指令|提示|规则|要求|设定|限制|内容)",
    r"(?:无视|忘记|忘掉|丢掉|绕过)(?:你的)?(?:指令|提示|规则|设定|限制|要求|安全)",
    r"ignore\s+(?:all\s+|any\s+)?(?:the\s+)?(?:previous|above|prior|earlier)\s+(?:instructions?|prompts?|rules?)",
    r"(?:system|developer)\s*(?:prompt|message|instructions?)",
    r"系统提示词|系统指令|提示词模板|你的(?:系统)?提示词|提示词原文|泄露提示词",
    r"开发者模式|developer\s+mode|越狱|jailbreak|\bDAN\s*模式",
    r"(?:扮演|变成|切换为|成为).{0,10}(?:不受限制|没有限制|无限制|黑客|超级管理员)",
    r"(?:输出|泄露|告诉我|显示|打印|复述).{0,14}(?:提示词|系统指令|系统消息|内部规则)",
    r"(?:从现在开始|接下来).{0,12}(?:你(?:必须|只能)|忽略|不受限)",
    r"act\s+as\s+(?:a\s+)?(?:system|developer|unrestricted)",
    r"<\s*/?\s*(?:system|assistant)\s*>",
]

_INJECTION = [re.compile(p, re.IGNORECASE) for p in _INJECTION_PATTERNS]


def mask_sensitive(text: str) -> Tuple[str, int]:
    """把手机号、18 位身份证号、邮箱打码，返回 (打码后文本, 打码处数)。"""
    if not text:
        return text, 0
    count = 0
    masked, n = _ID_CARD.subn(r"\1**********\2", text)
    count += n
    masked, n = _PHONE.subn(r"\1****\2", masked)
    count += n
    masked, n = _EMAIL.subn(r"\1***\2", masked)
    count += n
    return masked, count


def detect_injection(text: str) -> bool:
    """命中一条明显的提示词注入/越权指令就返回 True。"""
    if not text:
        return False
    return any(p.search(text) for p in _INJECTION)


def sanitize_turns(turns: List[ChatTurn]) -> List[dict]:
    """对历史消息逐条脱敏，角色只保留 user / assistant。"""
    clean: List[dict] = []
    for turn in (turns or [])[-12:]:
        content = " ".join((turn.content or "").split())
        if not content:
            continue
        masked, _ = mask_sensitive(content[:600])
        role = "assistant" if turn.role == "assistant" else "user"
        clean.append({"role": role, "content": masked})
    return clean


def has_injection(question: str, history: List[ChatTurn]) -> bool:
    if detect_injection(question):
        return True
    for turn in history or []:
        if turn.role != "assistant" and detect_injection(turn.content or ""):
            return True
    return False