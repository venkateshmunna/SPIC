/**
 * Generates selenium-tests/reports/selenium-test-report.xlsx
 * Uses exceljs when installed; falls back to zero-dependency Python OOXML writer.
 */

'use strict';

const fs = require('fs');
const path = require('path');
const { execFileSync } = require('child_process');

const REPORT_DIR = path.join(__dirname, 'reports');
const RESULTS_JSON = path.join(REPORT_DIR, 'selenium-results.json');
const REPORT_XLSX = path.join(REPORT_DIR, 'selenium-test-report.xlsx');
const PY_SCRIPT = path.join(__dirname, '..', 'scripts', 'generate_test_reports.py');

async function buildWithExcelJS(data) {
  const ExcelJS = require('exceljs');
  const wb = new ExcelJS.Workbook();
  wb.creator = 'SYNAPSE QA Automation';
  wb.created = new Date();

  const summarySheet = wb.addWorksheet('Summary', { views: [{ state: 'frozen', ySplit: 1 }] });
  summarySheet.columns = [
    { header: 'Metric', key: 'metric', width: 32 },
    { header: 'Value', key: 'value', width: 46 },
  ];
  const styleHeader = (row) => {
    row.eachCell((cell) => {
      cell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: 'FF1E293B' } };
      cell.font = { bold: true, color: { argb: 'FFFFFFFF' } };
      cell.alignment = { vertical: 'middle' };
    });
    row.height = 22;
  };
  styleHeader(summarySheet.getRow(1));

  const byModule = {};
  for (const c of data.cases) {
    if (!byModule[c.module]) byModule[c.module] = { total: 0, pass: 0, fail: 0, notRun: 0 };
    byModule[c.module].total++;
    if (c.status === 'PASS') byModule[c.module].pass++;
    else if (c.status === 'FAIL') byModule[c.module].fail++;
    else byModule[c.module].notRun++;
  }

  const metrics = [
    ['Test Suite', data.suite],
    ['Target URL', data.target],
    ['Execution Mode', data.mode],
    ['Timestamp (UTC)', data.executedAt],
    ['Total Test Cases', data.totalCases],
    ['Executed', data.executed],
    ['Passed', data.passed],
    ['Failed', data.failed],
    ['Not Run / Pending CI', data.skipped],
    ['Pass Rate (of executed)', data.executed ? `${((data.passed / data.executed) * 100).toFixed(1)}%` : 'N/A'],
    ['', ''],
    ['Module Breakdown', 'Total | Pass | Fail | Not Run'],
    ...Object.entries(byModule).map(([m, s]) => [m, `${s.total} | ${s.pass} | ${s.fail} | ${s.notRun}`]),
  ];
  metrics.forEach(([metric, value]) => summarySheet.addRow({ metric, value }));

  const detailSheet = wb.addWorksheet('Test Cases (300)', { views: [{ state: 'frozen', ySplit: 1 }] });
  detailSheet.columns = [
    { header: 'ID', key: 'id', width: 10 },
    { header: 'Module', key: 'module', width: 24 },
    { header: 'Category', key: 'category', width: 15 },
    { header: 'Test Case Title', key: 'title', width: 42 },
    { header: 'DOM Locator', key: 'locator', width: 28 },
    { header: 'Preconditions', key: 'preconditions', width: 32 },
    { header: 'Steps', key: 'steps', width: 46 },
    { header: 'Expected Result', key: 'expected', width: 36 },
    { header: 'Priority', key: 'priority', width: 10 },
    { header: 'Status', key: 'status', width: 12 },
    { header: 'Duration (ms)', key: 'durationMs', width: 14 },
    { header: 'Notes', key: 'notes', width: 42 },
  ];
  styleHeader(detailSheet.getRow(1));
  detailSheet.autoFilter = 'A1:L1';
  data.cases.forEach((c) => {
    const row = detailSheet.addRow(c);
    const statusCell = row.getCell('status');
    const fillMap = { PASS: 'FFDCFCE7', FAIL: 'FFFEE2E2', 'NOT RUN': 'FFFEF3C7' };
    if (fillMap[c.status]) {
      statusCell.fill = { type: 'pattern', pattern: 'solid', fgColor: { argb: fillMap[c.status] } };
      statusCell.alignment = { horizontal: 'center' };
    }
  });

  await wb.xlsx.writeFile(REPORT_XLSX);
  console.log(`[OK] Generated ${REPORT_XLSX} using exceljs`);
}

async function main() {
  if (!fs.existsSync(RESULTS_JSON)) {
    const { build300TestCatalog } = require('./tests/login-tests.js');
    const cases = build300TestCatalog();
    fs.mkdirSync(REPORT_DIR, { recursive: true });
    fs.writeFileSync(RESULTS_JSON, JSON.stringify({
      suite: 'Selenium Web E2E',
      target: process.env.BASE_URL || 'http://127.0.0.1:8000/app/',
      executedAt: new Date().toISOString(),
      totalCases: cases.length,
      executed: 0, passed: 0, failed: 0, skipped: cases.length,
      mode: 'catalog-only',
      cases,
    }, null, 2));
  }

  const data = JSON.parse(fs.readFileSync(RESULTS_JSON, 'utf8'));
  try {
    await buildWithExcelJS(data);
  } catch (err) {
    console.warn(`[INFO] exceljs unavailable (${err.message}); using stdlib Python XLSX generator.`);
    execFileSync('python', [PY_SCRIPT, '--suite', 'selenium'], { stdio: 'inherit' });
  }
}

main();
