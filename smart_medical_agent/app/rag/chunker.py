"""Markdown 标题感知的中文医疗文本分块器。"""

from __future__ import annotations

import re
from dataclasses import dataclass

_HEADING_RE = re.compile(r"^(#{1,3})\s+(.+?)\s*$")
_SENTENCE_SPLIT_RE = re.compile(r"(?<=[。！？；\n])")


@dataclass(frozen=True)
class TextChunk:
    section: str
    content: str
    chunk_index: int


def _split_long_block(text: str, max_chars: int, overlap: int) -> list[str]:
    """将超长段落按自然段与中文句边界切分，保留适量重叠避免上下文断裂。"""
    cleaned = text.strip()
    if not cleaned:
        return []
    if len(cleaned) <= max_chars:
        return [cleaned]

    units: list[str] = []
    for para in re.split(r"\n{2,}", cleaned):
        para = para.strip()
        if not para:
            continue
        if len(para) <= max_chars:
            units.append(para)
        else:
            for part in _SENTENCE_SPLIT_RE.split(para):
                part = part.strip()
                if not part:
                    continue
                if len(part) <= max_chars:
                    units.append(part)
                else:
                    # 极端无标点长行按固定窗口硬切
                    step = max(1, max_chars - overlap)
                    for start in range(0, len(part), step):
                        sub = part[start : start + max_chars].strip()
                        if sub:
                            units.append(sub)

    chunks: list[str] = []
    current = ""
    for unit in units:
        sep = "\n" if current else ""
        if len(current) + len(sep) + len(unit) <= max_chars:
            current = f"{current}{sep}{unit}"
        else:
            if current:
                chunks.append(current.strip())
                tail = current[-overlap:].strip() if overlap > 0 else ""
                if tail and len(tail) + 1 + len(unit) <= max_chars:
                    current = f"{tail}\n{unit}"
                else:
                    current = unit
            else:
                current = unit
    if current.strip():
        chunks.append(current.strip())
    return chunks


def split_medical_markdown(
    title: str,
    content: str,
    chunk_size: int = 550,
    chunk_overlap: int = 80,
) -> list[TextChunk]:
    """按 Markdown 标题（#/##/###）分节并在每个切片头部保留标题路径，确保语义独立完整。"""
    raw = (content or "").replace("\r\n", "\n").replace("\r", "\n").strip()
    if not raw:
        return []

    doc_title = (title or "").strip()
    sections: list[tuple[str, str]] = []
    current_h1 = doc_title
    current_h2 = ""
    current_h3 = ""
    buffer: list[str] = []

    def _current_section_label() -> str:
        parts = [p for p in (current_h2, current_h3) if p]
        if parts:
            return " / ".join(parts)
        return current_h1 or "正文"

    def _flush() -> None:
        nonlocal buffer
        body = "\n".join(buffer).strip()
        buffer = []
        if body:
            sections.append((_current_section_label(), body))

    for line in raw.split("\n"):
        m = _HEADING_RE.match(line.strip())
        if m:
            level = len(m.group(1))
            heading_text = m.group(2).strip()
            _flush()
            if level == 1:
                current_h1 = heading_text or doc_title
                current_h2 = ""
                current_h3 = ""
            elif level == 2:
                current_h2 = heading_text
                current_h3 = ""
            else:
                current_h3 = heading_text
        else:
            buffer.append(line)
    _flush()

    if not sections:
        sections.append((doc_title or "正文", raw))

    results: list[TextChunk] = []
    idx = 0
    for section_label, body in sections:
        header_prefix = (
            f"【{doc_title} - {section_label}】\n"
            if doc_title and section_label and section_label != doc_title
            else (f"【{doc_title or section_label}】\n" if (doc_title or section_label) else "")
        )
        effective_max = max(180, chunk_size - len(header_prefix))
        pieces = _split_long_block(body, max_chars=effective_max, overlap=chunk_overlap)
        for piece in pieces:
            results.append(
                TextChunk(
                    section=section_label,
                    content=f"{header_prefix}{piece}".strip(),
                    chunk_index=idx,
                )
            )
            idx += 1

    return results
