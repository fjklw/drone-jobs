"""PC 에서 보기 쉬운 엑셀 (output/채용공고.xlsx). 저장소에는 올리지 않음."""
from __future__ import annotations

from datetime import date, datetime
from pathlib import Path

from openpyxl import Workbook
from openpyxl.styles import Alignment, Font, PatternFill
from openpyxl.utils import get_column_letter

from .models import Job

HEAD = ["신규", "마감", "D-day", "회사", "공고 제목", "분야", "직무", "경력", "학력", "지역", "고용형태", "등록일", "수집처", "링크"]
WIDTH = [6, 11, 7, 22, 60, 16, 18, 14, 10, 16, 12, 11, 10, 10]


def write(jobs: list[Job], first: dict[str, str], status: dict[str, str], now: datetime,
          path: Path, today: date) -> Path:
    wb = Workbook()
    ws = wb.active
    ws.title = "채용공고"
    ws.append(HEAD)
    for c in ws[1]:
        c.font = Font(bold=True, color="FFFFFF")
        c.fill = PatternFill("solid", fgColor="1F4E78")
        c.alignment = Alignment(horizontal="center")
    t = today.isoformat()
    for j in sorted(jobs, key=lambda j: (j.end or "9999", j.company)):
        left = (date.fromisoformat(j.end) - today).days if j.end else None
        ws.append([
            "신규" if first.get(j.key) == t else "",
            j.end or j.end_text or "상시",
            "" if left is None else ("오늘" if left == 0 else f"D-{left}"),
            j.company, j.title, ", ".join(j.groups), ", ".join(r for r in j.roles if r != "기타"),
            j.career, j.edu, j.location, j.emp_type, j.posted,
            " · ".join([j.source] + [a["source"] for a in j.alt]),
            "열기",
        ])
        r = ws.max_row
        ws.cell(r, len(HEAD)).hyperlink = j.url
        ws.cell(r, len(HEAD)).font = Font(color="0563C1", underline="single")
        if left is not None and left <= 3:
            ws.cell(r, 3).font = Font(bold=True, color="C00000")
    for i, w in enumerate(WIDTH, 1):
        ws.column_dimensions[get_column_letter(i)].width = w
    ws.freeze_panes = "A2"
    ws.auto_filter.ref = ws.dimensions

    st = wb.create_sheet("수집 현황")
    st.append(["갱신", now.strftime("%Y-%m-%d %H:%M")])
    for k, v in status.items():
        st.append([k, v])
    st.column_dimensions["A"].width = 14
    st.column_dimensions["B"].width = 90
    path.parent.mkdir(parents=True, exist_ok=True)
    wb.save(path)
    return path
