import re
from pathlib import Path
from typing import List

from langchain_core.documents import Document

CLAUSE_RE = re.compile(r"^第[一二三四五六七八九十百零0-9]+条")
SPLIT_RE = re.compile(r"[\s　]+")


def _split_doc(path: Path) -> List[Document]:
    """按「第 N 条」切块：一条＝一个 Document，metadata 里带 id/doc/clause 供引用。"""
    doc = path.stem
    docs: List[Document] = []
    clause: str | None = None
    buf: List[str] = []

    def flush() -> None:
        if clause and buf:
            docs.append(
                Document(
                    page_content="".join(buf).strip(),
                    metadata={"id": doc + "#" + clause, "doc": doc, "clause": clause},
                )
            )

    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line:
            continue
        if CLAUSE_RE.match(line):
            flush()
            parts = SPLIT_RE.split(line, maxsplit=1)
            clause = parts[0] + (" " + parts[1] if len(parts) > 1 else "")
            buf = []
        elif clause is not None:
            buf.append(line)
    flush()
    return docs


def load(dir_path: Path) -> List[Document]:
    if not dir_path.is_dir():
        return []
    documents: List[Document] = []
    for path in sorted(dir_path.glob("*.md")):
        documents.extend(_split_doc(path))
    return documents
