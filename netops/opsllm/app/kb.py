"""知识库文档管理：直接读写 data/regulations 下的 Markdown 文件。

安全约束：文件名只允许中英文、数字、下划线、短横线、括号，禁止路径分隔符与 ..，
避免管理接口被用来读写语料目录之外的文件。
"""
import os
import re
from datetime import datetime
from pathlib import Path
from typing import List

from . import corpus
from .config import settings
from .schemas import KbDocDetail, KbDocSummary

NAME_RE = re.compile(r"^[A-Za-z0-9\u4e00-\u9fff_\-（）()]{1,60}\.md$")


def _dir() -> Path:
    return Path(settings.data_dir)


def _path(name: str) -> Path:
    if not NAME_RE.match(name or "") or ".." in name:
        raise ValueError("文件名不合法：只允许 1~60 个中英文/数字/括号/短横线字符并以 .md 结尾")
    return _dir() / name


def _count_clauses(text: str) -> int:
    return sum(1 for line in text.splitlines() if corpus.CLAUSE_RE.match(line.strip()))


def _title(text: str, fallback: str) -> str:
    for line in text.splitlines():
        stripped = line.strip()
        if stripped.startswith("# "):
            return stripped[2:].strip() or fallback
    return fallback


def _summary(path: Path, text: str) -> KbDocSummary:
    stat = path.stat()
    return KbDocSummary(
        name=path.name,
        title=_title(text, path.stem),
        clauses=_count_clauses(text),
        size=stat.st_size,
        updated_at=datetime.fromtimestamp(stat.st_mtime).strftime("%Y-%m-%d %H:%M"),
    )


def list_docs() -> List[KbDocSummary]:
    directory = _dir()
    if not directory.is_dir():
        return []
    items: List[KbDocSummary] = []
    for path in sorted(directory.glob("*.md")):
        items.append(_summary(path, path.read_text(encoding="utf-8")))
    return items


def read_doc(name: str) -> KbDocDetail:
    path = _path(name)
    if not path.is_file():
        raise FileNotFoundError("知识库文档不存在：" + name)
    text = path.read_text(encoding="utf-8")
    base = _summary(path, text)
    return KbDocDetail(**base.model_dump(), content=text)


def save_doc(name: str, content: str) -> KbDocDetail:
    path = _path(name)
    text = (content or "").replace("\r\n", "\n").replace("\r", "\n").strip() + "\n"
    if not text.strip():
        raise ValueError("文档内容不能为空")
    if _count_clauses(text) == 0:
        raise ValueError("文档至少要有一条以「第X条」开头的条款，否则问答检索无法切分")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(text, encoding="utf-8")
    return read_doc(name)


def delete_doc(name: str) -> None:
    path = _path(name)
    if not path.is_file():
        raise FileNotFoundError("知识库文档不存在：" + name)
    # Windows 下部分目录 ACL 会静默忽略 unlink；移到语料目录外的 _trash 并加时间戳，
    # 语义上等同删除（不再被 glob("*.md") 加载），同时保留误删恢复的可能。
    trash = _dir().parent / "_trash"
    trash.mkdir(parents=True, exist_ok=True)
    target = trash / (datetime.now().strftime("%Y%m%d%H%M%S") + "-" + path.name)
    os.replace(path, target)