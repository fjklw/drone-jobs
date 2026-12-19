"""여러 수집기가 쓰는 날짜 변환"""
from __future__ import annotations

import re
from datetime import date


def md_to_iso(month: int, day: int, today: date) -> str:
    """연도 없는 '월/일' 마감일 → 가장 가까운 앞날 (12월에 본 01/05 는 내년)"""
    try:
        d = date(today.year, month, day)
    except ValueError:
        return ""
    if (today - d).days > 60:          # 두 달 넘게 지난 날짜면 내년으로 본다
        try:
            d = date(today.year + 1, month, day)
        except ValueError:
            return ""
    return d.isoformat()


def yymmdd_to_iso(s: str) -> str:
    """'26/12/19' 또는 '26.12.19' → '2026-12-19'"""
    m = re.fullmatch(r"\s*(\d{2})[./-](\d{1,2})[./-](\d{1,2})\s*", s or "")
    if not m:
        return ""
    try:
        return date(2000 + int(m.group(1)), int(m.group(2)), int(m.group(3))).isoformat()
    except ValueError:
        return ""


def ymd_to_iso(s: str) -> str:
    """'2026.12.19' / '2026-12-19' / '2026/12/19' / '20261219' 앞부분 → '2026-12-19'"""
    m = re.search(r"(20\d{2})[./-]?\s*(\d{1,2})[./-]?\s*(\d{1,2})", s or "")
    if not m:
        return ""
    try:
        return date(int(m.group(1)), int(m.group(2)), int(m.group(3))).isoformat()
    except ValueError:
        return ""
