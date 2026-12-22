"""Zero-dependency OOXML (.xlsx) workbook writer using Python stdlib only."""

from __future__ import annotations

import zipfile
from dataclasses import dataclass, field
from pathlib import Path
from typing import Iterable, List, Optional, Sequence
from xml.sax.saxutils import escape


@dataclass
class SheetSpec:
    name: str
    headers: Sequence[str]
    rows: Sequence[Sequence[object]]
    col_widths: Optional[Sequence[float]] = None
    freeze_header: bool = True
    auto_filter: bool = True
    status_cols: Sequence[int] = field(default_factory=tuple)


# Style indices matching xl/styles.xml below
STYLE_DEFAULT = 0
STYLE_HEADER = 1
STYLE_CRIT = 2      # Red tint
STYLE_HIGH = 3      # Deep orange tint
STYLE_MEDIUM = 4    # Amber tint
STYLE_LOW = 5       # Blue tint
STYLE_PASS = 6      # Green tint
STYLE_FAIL = 7      # Red tint
STYLE_SKIP = 8      # Gray tint
STYLE_INFO = 9      # Slate/cyan tint
STYLE_BOLD = 10


def _sanitize_sheet_name(name: str, used: set[str]) -> str:
    invalid = set('[]:*?/\\')
    cleaned = ''.join('_' if ch in invalid else ch for ch in str(name)).strip() or 'Sheet'
    cleaned = cleaned[:31]
    candidate = cleaned
    counter = 1
    while candidate.lower() in used:
        suffix = f"_{counter}"
        candidate = f"{cleaned[:31 - len(suffix)]}{suffix}"
        counter += 1
    used.add(candidate.lower())
    return candidate


def _col_letter(idx_zero_based: int) -> str:
    result = ''
    n = idx_zero_based + 1
    while n > 0:
        n, rem = divmod(n - 1, 26)
        result = chr(65 + rem) + result
    return result


def _status_style(value: object) -> int:
    text = str(value).strip().upper()
    if text in {'CRITICAL', 'FAIL', 'FAILED', 'ERROR'}:
        return STYLE_CRIT
    if text in {'HIGH', 'BLOCKED'}:
        return STYLE_HIGH
    if text in {'MEDIUM', 'WARNING', 'WARN', 'PARTIAL', 'NOT RUN', 'PENDING', 'PENDING CI'}:
        return STYLE_MEDIUM
    if text in {'LOW', 'INFO', 'INFORMATIONAL', 'POSITIVE'}:
        return STYLE_LOW
    if text in {'PASS', 'PASSED', 'OK', 'MITIGATED', 'VERIFIED', 'GOOD', 'SECURE'}:
        return STYLE_PASS
    if text in {'SKIP', 'SKIPPED', 'N/A', 'NA'}:
        return STYLE_SKIP
    return STYLE_DEFAULT


def _cell_xml(ref: str, value: object, style: int) -> str:
    if value is None:
        return f'<c r="{ref}" s="{style}"/>'
    if isinstance(value, bool):
        return f'<c r="{ref}" t="b" s="{style}"><v>{1 if value else 0}</v></c>'
    if isinstance(value, (int, float)) and not isinstance(value, bool):
        return f'<c r="{ref}" s="{style}"><v>{value}</v></c>'
    text = str(value)
    # Remove illegal XML 1.0 control chars
    sanitized = ''.join(
        ch for ch in text if ch in ('\t', '\n', '\r') or ord(ch) >= 0x20
    )
    return f'<c r="{ref}" t="inlineStr" s="{style}"><is><t xml:space="preserve">{escape(sanitized)}</t></is></c>'


def _compute_widths(sheet: SheetSpec) -> List[float]:
    if sheet.col_widths and len(sheet.col_widths) == len(sheet.headers):
        return list(sheet.col_widths)
    widths: List[float] = []
    for col_idx, header in enumerate(sheet.headers):
        max_len = len(str(header))
        for row in sheet.rows[:400]:
            if col_idx < len(row) and row[col_idx] is not None:
                first_line = max((len(line) for line in str(row[col_idx]).splitlines()), default=0)
                if first_line > max_len:
                    max_len = first_line
        widths.append(min(max(max_len + 3, 10), 62))
    return widths


def _worksheet_xml(sheet: SheetSpec) -> str:
    widths = _compute_widths(sheet)
    last_col = _col_letter(max(len(sheet.headers) - 1, 0))
    last_row = max(len(sheet.rows) + 1, 1)

    parts = [
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',
        '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">',
        f'<dimension ref="A1:{last_col}{last_row}"/>',
        '<sheetViews><sheetView workbookViewId="0">',
    ]
    if sheet.freeze_header:
        parts.append('<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>')
    parts.append('</sheetView></sheetViews>')
    parts.append('<sheetFormatPr defaultRowHeight="18"/>')

    parts.append('<cols>')
    for idx, width in enumerate(widths, start=1):
        parts.append(f'<col min="{idx}" max="{idx}" width="{width:.1f}" customWidth="1"/>')
    parts.append('</cols>')

    parts.append('<sheetData>')
    # Header row
    header_cells = [
        _cell_xml(f'{_col_letter(c)}1', h, STYLE_HEADER)
        for c, h in enumerate(sheet.headers)
    ]
    parts.append(f'<row r="1" ht="24" customHeight="1">{"".join(header_cells)}</row>')

    # Data rows
    status_col_set = set(sheet.status_cols)
    for r_idx, row in enumerate(sheet.rows, start=2):
        cells = []
        for c_idx in range(len(sheet.headers)):
            val = row[c_idx] if c_idx < len(row) else ''
            style = _status_style(val) if c_idx in status_col_set else STYLE_DEFAULT
            cells.append(_cell_xml(f'{_col_letter(c_idx)}{r_idx}', val, style))
        parts.append(f'<row r="{r_idx}">{"".join(cells)}</row>')

    parts.append('</sheetData>')
    if sheet.auto_filter and sheet.headers:
        parts.append(f'<autoFilter ref="A1:{last_col}{last_row}"/>')
    parts.append('</worksheet>')
    return ''.join(parts)


def _styles_xml() -> str:
    return (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">'
        '<fonts count="6">'
        '<font><sz val="10"/><name val="Calibri"/><color rgb="FF1F2937"/></font>'                # 0 default
        '<font><b/><sz val="10"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>'             # 1 header white
        '<font><b/><sz val="10"/><name val="Calibri"/><color rgb="FF991B1B"/></font>'             # 2 red bold
        '<font><b/><sz val="10"/><name val="Calibri"/><color rgb="FF9A3412"/></font>'             # 3 orange bold
        '<font><b/><sz val="10"/><name val="Calibri"/><color rgb="FF166534"/></font>'             # 4 green bold
        '<font><b/><sz val="10"/><name val="Calibri"/><color rgb="FF1E40AF"/></font>'             # 5 blue bold
        '</fonts>'
        '<fills count="9">'
        '<fill><patternFill patternType="none"/></fill>'                                          # 0 none
        '<fill><patternFill patternType="gray125"/></fill>'                                       # 1 gray125
        '<fill><patternFill patternType="solid"><fgColor rgb="FF1E293B"/></patternFill></fill>'   # 2 header slate
        '<fill><patternFill patternType="solid"><fgColor rgb="FFFEE2E2"/></patternFill></fill>'   # 3 red bg
        '<fill><patternFill patternType="solid"><fgColor rgb="FFFFEDD5"/></patternFill></fill>'   # 4 orange bg
        '<fill><patternFill patternType="solid"><fgColor rgb="FFFEF3C7"/></patternFill></fill>'   # 5 amber bg
        '<fill><patternFill patternType="solid"><fgColor rgb="FFDBEAFE"/></patternFill></fill>'   # 6 blue bg
        '<fill><patternFill patternType="solid"><fgColor rgb="FFDCFCE7"/></patternFill></fill>'   # 7 green bg
        '<fill><patternFill patternType="solid"><fgColor rgb="FFF3F4F6"/></patternFill></fill>'   # 8 gray bg
        '</fills>'
        '<borders count="2">'
        '<border><left/><right/><top/><bottom/><diagonal/></border>'
        '<border>'
        '<left style="thin"><color rgb="FFE2E8F0"/></left>'
        '<right style="thin"><color rgb="FFE2E8F0"/></right>'
        '<top style="thin"><color rgb="FFE2E8F0"/></top>'
        '<bottom style="thin"><color rgb="FFE2E8F0"/></bottom>'
        '<diagonal/>'
        '</border>'
        '</borders>'
        '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>'
        '<cellXfs count="11">'
        '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>'  # 0 default
        '<xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>'  # 1 header
        '<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 2 crit/fail
        '<xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 3 high
        '<xf numFmtId="0" fontId="3" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 4 medium
        '<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 5 low/info
        '<xf numFmtId="0" fontId="4" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 6 pass
        '<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 7 fail
        '<xf numFmtId="0" fontId="0" fillId="8" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 8 skip
        '<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="top"/></xf>'  # 9 info
        '<xf numFmtId="0" fontId="0" fillId="8" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>'  # 10 bold/sub
        '</cellXfs>'
        '</styleSheet>'
    )


def write_workbook(path: str | Path, sheets: Iterable[SheetSpec]) -> Path:
    sheet_list = list(sheets)
    out_path = Path(path)
    out_path.parent.mkdir(parents=True, exist_ok=True)

    used_names: set[str] = set()
    safe_names = [_sanitize_sheet_name(s.name, used_names) for s in sheet_list]

    overrides = ''.join(
        f'<Override PartName="/xl/worksheets/sheet{i}.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>'
        for i in range(1, len(sheet_list) + 1)
    )
    content_types = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">'
        '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>'
        '<Default Extension="xml" ContentType="application/xml"/>'
        '<Override PartName="/xl/workbook.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>'
        '<Override PartName="/xl/styles.xml" '
        'ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>'
        f'{overrides}'
        '</Types>'
    )
    root_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        '<Relationship Id="rId1" '
        'Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" '
        'Target="xl/workbook.xml"/>'
        '</Relationships>'
    )
    wb_sheets = ''.join(
        f'<sheet name="{escape(name)}" sheetId="{i}" r:id="rId{i}"/>'
        for i, name in enumerate(safe_names, start=1)
    )
    workbook_xml = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" '
        'xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">'
        f'<sheets>{wb_sheets}</sheets>'
        '</workbook>'
    )
    wb_rels_items = ''.join(
        f'<Relationship Id="rId{i}" '
        'Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" '
        f'Target="worksheets/sheet{i}.xml"/>'
        for i in range(1, len(sheet_list) + 1)
    )
    styles_rid = len(sheet_list) + 1
    wb_rels = (
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>'
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">'
        f'{wb_rels_items}'
        f'<Relationship Id="rId{styles_rid}" '
        'Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" '
        'Target="styles.xml"/>'
        '</Relationships>'
    )

    with zipfile.ZipFile(out_path, 'w', compression=zipfile.ZIP_DEFLATED) as zf:
        zf.writestr('[Content_Types].xml', content_types)
        zf.writestr('_rels/.rels', root_rels)
        zf.writestr('xl/workbook.xml', workbook_xml)
        zf.writestr('xl/_rels/workbook.xml.rels', wb_rels)
        zf.writestr('xl/styles.xml', _styles_xml())
        for idx, sheet in enumerate(sheet_list, start=1):
            zf.writestr(f'xl/worksheets/sheet{idx}.xml', _worksheet_xml(sheet))

    return out_path
