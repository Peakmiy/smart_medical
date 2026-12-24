"""PDF 纯文本提取工具（基于 pypdf）。"""

from __future__ import annotations

import base64
import io
import re

from pypdf import PdfReader


def extract_text_from_pdf_bytes(pdf_bytes: bytes) -> str:
    """从 PDF 二进制字节中提取可读正文，并规范化多余空行。"""
    if not pdf_bytes:
        raise ValueError("PDF 文件内容为空")

    reader = PdfReader(io.BytesIO(pdf_bytes))
    if reader.is_encrypted:
        raise ValueError("暂不支持解析加密受保护的 PDF 文件，请先解除密码保护")

    pages: list[str] = []
    for page in reader.pages:
        text = (page.extract_text() or "").strip()
        if text:
            pages.append(text)

    combined = "\n\n".join(pages)
    combined = re.sub(r"\r\n?", "\n", combined)
    combined = re.sub(r"\n{3,}", "\n\n", combined).strip()

    if not combined:
        raise ValueError("未能从 PDF 中提取到文本内容（可能是纯扫描图片型 PDF），请转换为可复制文本或 Markdown 后上传")
    return combined


def extract_text_from_pdf_base64(content_base64: str) -> str:
    try:
        raw = base64.b64decode(content_base64, validate=True)
    except Exception as exc:
        raise ValueError(f"无效的 Base64 PDF 数据: {exc}") from exc
    return extract_text_from_pdf_bytes(raw)
