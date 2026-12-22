"""Generates Excel reports (.xlsx) for Selenium, Appium, and Load test suites."""

from __future__ import annotations

import argparse
import json
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(Path(__file__).resolve().parent))

from xlsx_writer import SheetSpec, write_workbook  # noqa: E402


def _build_e2e_workbook(json_path: Path, xlsx_path: Path, locator_label: str) -> None:
    data = json.loads(json_path.read_text(encoding='utf-8'))
    cases = data.get('cases', [])

    module_stats: dict[str, Counter] = {}
    for c in cases:
        m = c.get('module', 'General')
        module_stats.setdefault(m, Counter())
        module_stats[m]['total'] += 1
        module_stats[m][c.get('status', 'NOT RUN')] += 1

    executed = int(data.get('executed', 0))
    passed = int(data.get('passed', 0))
    failed = int(data.get('failed', 0))
    skipped = int(data.get('skipped', len(cases) - executed))
    pass_rate = f'{(passed / executed) * 100:.1f}%' if executed else 'N/A (not executed)'

    summary_rows = [
        ['Test Suite', data.get('suite', '')],
        ['Target', data.get('target', '')],
        ['Execution Mode', data.get('mode', '')],
        ['Timestamp (UTC)', data.get('executedAt', '')],
        ['Total Test Cases', len(cases)],
        ['Executed', executed],
        ['Passed', passed],
        ['Failed', failed],
        ['Not Run / Pending CI', skipped],
        ['Pass Rate (of executed)', pass_rate],
        ['', ''],
        ['Module Name', 'Total | Pass | Fail | Not Run'],
    ]
    for mod, cnt in module_stats.items():
        summary_rows.append([
            mod,
            f"{cnt['total']} | {cnt['PASS']} | {cnt['FAIL']} | {cnt['NOT RUN']}",
        ])

    detail_rows = [
        [
            c.get('id', ''),
            c.get('module', ''),
            c.get('category', ''),
            c.get('title', ''),
            c.get('locator', ''),
            c.get('preconditions', ''),
            c.get('steps', ''),
            c.get('expected', ''),
            c.get('priority', ''),
            c.get('status', 'NOT RUN'),
            c.get('durationMs', 0),
            c.get('notes', ''),
        ]
        for c in cases
    ]

    write_workbook(
        xlsx_path,
        [
            SheetSpec(
                name='Summary',
                headers=['Metric / Module', 'Value / Breakdown'],
                rows=summary_rows,
                col_widths=[34, 48],
            ),
            SheetSpec(
                name='Test Cases (300)',
                headers=[
                    'ID',
                    'Module',
                    'Category',
                    'Test Case Title',
                    locator_label,
                    'Preconditions',
                    'Steps',
                    'Expected Result',
                    'Priority',
                    'Status',
                    'Duration (ms)',
                    'Notes',
                ],
                rows=detail_rows,
                col_widths=[10, 25, 15, 42, 28, 32, 46, 36, 10, 12, 13, 40],
                status_cols=(8, 9),
            ),
        ],
    )
    print(f'[OK] Wrote {xlsx_path} ({len(cases)} test cases)')


def _build_load_workbook(json_path: Path, xlsx_path: Path) -> None:
    data = json.loads(json_path.read_text(encoding='utf-8'))
    lat = data.get('latencyMs', {})
    statuses = data.get('statusCodes', {})
    status_str = ', '.join(f'{k}: {v}' for k, v in sorted(statuses.items())) or 'None'
    err_rate = float(data.get('errorRatePct', 0))
    overall_status = 'PASS' if err_rate < 5.0 and float(lat.get('p95', 0)) < 1500 else 'WARNING'

    summary_rows = [
        ['Test Suite', data.get('suite', 'Baseline Load Test')],
        ['Target URL', data.get('target', '')],
        ['Environment Note', data.get('environmentNote', '')],
        ['Timestamp (UTC)', data.get('executedAt', '')],
        ['Overall Threshold Status', overall_status],
        ['Virtual Users (VUs)', data.get('virtualUsers', 0)],
        ['Configured Duration (s)', data.get('configuredDurationSec', 0)],
        ['Actual Duration (s)', data.get('actualDurationSec', 0)],
        ['Think Time (ms)', data.get('thinkTimeMs', 0)],
        ['Total Requests', data.get('totalRequests', 0)],
        ['Total Errors', data.get('totalErrors', 0)],
        ['Error Rate (%)', err_rate],
        ['Requests / Second (RPS)', data.get('rps', 0)],
        ['Response Time Min (ms)', lat.get('min', 0)],
        ['Response Time Avg (ms)', lat.get('avg', 0)],
        ['Response Time p50 / Median (ms)', lat.get('p50', 0)],
        ['Response Time p95 (ms)', lat.get('p95', 0)],
        ['Response Time p99 (ms)', lat.get('p99', 0)],
        ['Response Time Max (ms)', lat.get('max', 0)],
        ['HTTP Status Distribution', status_str],
    ]

    endpoint_rows = [
        [
            ep.get('endpoint', ''),
            ep.get('requests', 0),
            ep.get('errors', 0),
            ep.get('errorRatePct', 0),
            ep.get('rps', 0),
            ep.get('minMs', 0),
            ep.get('avgMs', 0),
            ep.get('p50Ms', 0),
            ep.get('p95Ms', 0),
            ep.get('p99Ms', 0),
            ep.get('maxMs', 0),
            json.dumps(ep.get('statusCodes', {})),
        ]
        for ep in data.get('endpoints', [])
    ]

    timeline_rows = [
        [row.get('second', 0), row.get('requests', 0), row.get('errors', 0), row.get('avgMs', 0)]
        for row in data.get('timeline', [])
    ]

    write_workbook(
        xlsx_path,
        [
            SheetSpec(
                name='Summary',
                headers=['Metric', 'Value'],
                rows=summary_rows,
                col_widths=[34, 48],
                status_cols=(1,),
            ),
            SheetSpec(
                name='Endpoint Metrics',
                headers=[
                    'Endpoint', 'Requests', 'Errors', 'Error Rate (%)', 'RPS',
                    'Min (ms)', 'Avg (ms)', 'p50 (ms)', 'p95 (ms)', 'p99 (ms)', 'Max (ms)', 'Status Codes',
                ],
                rows=endpoint_rows,
                col_widths=[20, 12, 10, 14, 12, 11, 11, 11, 11, 11, 11, 22],
            ),
            SheetSpec(
                name='Per-Second Timeline',
                headers=['Second', 'Requests', 'Errors', 'Avg Latency (ms)'],
                rows=timeline_rows,
                col_widths=[12, 14, 12, 18],
            ),
        ],
    )
    print(f'[OK] Wrote {xlsx_path}')


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument('--suite', choices=['selenium', 'appium', 'load', 'all'], default='all')
    args = parser.parse_args()

    if args.suite in {'selenium', 'all'}:
        j = ROOT / 'selenium-tests' / 'reports' / 'selenium-results.json'
        if j.exists():
            _build_e2e_workbook(j, ROOT / 'selenium-tests' / 'reports' / 'selenium-test-report.xlsx', 'DOM Locator')
    if args.suite in {'appium', 'all'}:
        j = ROOT / 'appium-tests' / 'reports' / 'appium-results.json'
        if j.exists():
            _build_e2e_workbook(j, ROOT / 'appium-tests' / 'reports' / 'appium-test-report.xlsx', 'Compose Locator')
    if args.suite in {'load', 'all'}:
        j = ROOT / 'load-tests' / 'reports' / 'load-test-results.json'
        if j.exists():
            _build_load_workbook(j, ROOT / 'load-tests' / 'reports' / 'load-test-report.xlsx')


if __name__ == '__main__':
    main()
