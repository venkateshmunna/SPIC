/**
 * Zero-dependency Node.js Baseline Load Tester for SYNAPSE API
 *
 * Defaults: 100 concurrent virtual users for 60 seconds (1 minute)
 * Targets read-only, non-destructive endpoints: /health, /api/models
 *
 * Outputs:
 *   load-tests/reports/load-test-results.json
 *   load-tests/reports/load-test-report.xlsx
 */

'use strict';

const fs = require('fs');
const http = require('http');
const https = require('https');
const path = require('path');
const { performance } = require('perf_hooks');
const { execFileSync } = require('child_process');

const BASE_URL = (process.env.BASE_URL || 'http://127.0.0.1:8000').replace(/\/+$/, '');
const VUS = Number(process.env.VUS || 100);
const DURATION_SEC = Number(process.env.DURATION_SEC || 60);
const THINK_TIME_MS = Number(process.env.THINK_TIME_MS || 200);
const ENDPOINTS = (process.env.ENDPOINTS || '/health,/api/models').split(',').map(s => s.trim()).filter(Boolean);
const REPORT_DIR = path.join(__dirname, 'reports');
const RESULTS_JSON = path.join(REPORT_DIR, 'load-test-results.json');
const PY_SCRIPT = path.join(__dirname, '..', 'scripts', 'generate_test_reports.py');

function requestOnce(urlString, agent) {
  return new Promise((resolve) => {
    const u = new URL(urlString);
    const mod = u.protocol === 'https:' ? https : http;
    const t0 = performance.now();
    const req = mod.request(
      {
        hostname: u.hostname,
        port: u.port || (u.protocol === 'https:' ? 443 : 80),
        path: u.pathname + u.search,
        method: 'GET',
        agent,
        timeout: 10000,
      },
      (res) => {
        res.on('data', () => {});
        res.on('end', () => {
          resolve({ status: res.statusCode || 0, ms: performance.now() - t0, error: null });
        });
      }
    );
    req.on('timeout', () => {
      req.destroy(new Error('timeout'));
    });
    req.on('error', (err) => {
      resolve({ status: 0, ms: performance.now() - t0, error: err.message });
    });
    req.end();
  });
}

function percentile(sorted, p) {
  if (!sorted.length) return 0;
  const idx = Math.min(sorted.length - 1, Math.max(0, Math.ceil((p / 100) * sorted.length) - 1));
  return sorted[idx];
}

function sleep(ms) {
  return new Promise((r) => setTimeout(r, ms));
}

async function run() {
  fs.mkdirSync(REPORT_DIR, { recursive: true });
  const isHttps = BASE_URL.startsWith('https:');
  const agent = isHttps
    ? new https.Agent({ keepAlive: true, maxSockets: VUS })
    : new http.Agent({ keepAlive: true, maxSockets: VUS });

  const startMs = Date.now();
  const endMs = startMs + DURATION_SEC * 1000;
  const perEndpoint = {};
  for (const ep of ENDPOINTS) {
    perEndpoint[ep] = { latencies: [], statuses: {}, errors: 0, total: 0 };
  }
  const allLatencies = [];
  const allStatuses = {};
  let totalErrors = 0;

  // Per-second throughput buckets for chart/table in Excel
  const timeline = {};

  console.log(`[LOAD] Starting baseline test: ${VUS} VUs for ${DURATION_SEC}s against ${BASE_URL}`);
  console.log(`[LOAD] Endpoints: ${ENDPOINTS.join(', ')}`);

  async function worker(id) {
    let i = id % ENDPOINTS.length;
    while (Date.now() < endMs) {
      const ep = ENDPOINTS[i % ENDPOINTS.length];
      i++;
      const res = await requestOnce(`${BASE_URL}${ep}`, agent);
      const secBucket = Math.floor((Date.now() - startMs) / 1000);
      if (!timeline[secBucket]) timeline[secBucket] = { count: 0, errors: 0, sumMs: 0 };
      timeline[secBucket].count++;
      timeline[secBucket].sumMs += res.ms;

      allLatencies.push(res.ms);
      allStatuses[res.status] = (allStatuses[res.status] || 0) + 1;
      perEndpoint[ep].total++;
      perEndpoint[ep].latencies.push(res.ms);
      perEndpoint[ep].statuses[res.status] = (perEndpoint[ep].statuses[res.status] || 0) + 1;

      if (res.error || res.status >= 400 || res.status === 0) {
        totalErrors++;
        perEndpoint[ep].errors++;
        timeline[secBucket].errors++;
      }

      if (THINK_TIME_MS > 0 && Date.now() < endMs) {
        await sleep(THINK_TIME_MS);
      }
    }
  }

  await Promise.all(Array.from({ length: VUS }, (_, i) => worker(i)));
  agent.destroy();

  const actualDurationSec = Math.max((Date.now() - startMs) / 1000, 0.001);
  allLatencies.sort((a, b) => a - b);
  const totalRequests = allLatencies.length;
  const avgMs = totalRequests ? allLatencies.reduce((s, v) => s + v, 0) / totalRequests : 0;
  const rps = totalRequests / actualDurationSec;

  const endpointSummary = ENDPOINTS.map((ep) => {
    const d = perEndpoint[ep];
    d.latencies.sort((a, b) => a - b);
    const epAvg = d.total ? d.latencies.reduce((s, v) => s + v, 0) / d.total : 0;
    return {
      endpoint: ep,
      requests: d.total,
      errors: d.errors,
      errorRatePct: d.total ? Number(((d.errors / d.total) * 100).toFixed(2)) : 0,
      rps: Number((d.total / actualDurationSec).toFixed(2)),
      minMs: Number((d.latencies[0] || 0).toFixed(2)),
      avgMs: Number(epAvg.toFixed(2)),
      p50Ms: Number(percentile(d.latencies, 50).toFixed(2)),
      p95Ms: Number(percentile(d.latencies, 95).toFixed(2)),
      p99Ms: Number(percentile(d.latencies, 99).toFixed(2)),
      maxMs: Number((d.latencies[d.latencies.length - 1] || 0).toFixed(2)),
      statusCodes: d.statuses,
    };
  });

  const timelineRows = Object.keys(timeline)
    .map(Number)
    .sort((a, b) => a - b)
    .map((sec) => ({
      second: sec + 1,
      requests: timeline[sec].count,
      errors: timeline[sec].errors,
      avgMs: Number((timeline[sec].sumMs / Math.max(timeline[sec].count, 1)).toFixed(2)),
    }));

  const report = {
    suite: 'Baseline Load Test',
    target: BASE_URL,
    executedAt: new Date().toISOString(),
    environmentNote: process.env.LOAD_ENV_NOTE || 'Configured BASE_URL target',
    virtualUsers: VUS,
    configuredDurationSec: DURATION_SEC,
    actualDurationSec: Number(actualDurationSec.toFixed(2)),
    thinkTimeMs: THINK_TIME_MS,
    totalRequests,
    totalErrors,
    errorRatePct: totalRequests ? Number(((totalErrors / totalRequests) * 100).toFixed(2)) : 0,
    rps: Number(rps.toFixed(2)),
    latencyMs: {
      min: Number((allLatencies[0] || 0).toFixed(2)),
      avg: Number(avgMs.toFixed(2)),
      p50: Number(percentile(allLatencies, 50).toFixed(2)),
      p95: Number(percentile(allLatencies, 95).toFixed(2)),
      p99: Number(percentile(allLatencies, 99).toFixed(2)),
      max: Number((allLatencies[allLatencies.length - 1] || 0).toFixed(2)),
    },
    statusCodes: allStatuses,
    endpoints: endpointSummary,
    timeline: timelineRows,
  };

  fs.writeFileSync(RESULTS_JSON, JSON.stringify(report, null, 2), 'utf8');
  console.log(`[LOAD] Done: ${totalRequests} reqs in ${report.actualDurationSec}s | ${report.rps} req/sec | avg=${report.latencyMs.avg}ms min=${report.latencyMs.min}ms max=${report.latencyMs.max}ms p95=${report.latencyMs.p95}ms errors=${totalErrors}`);

  execFileSync('python', [PY_SCRIPT, '--suite', 'load'], { stdio: 'inherit' });
}

run().catch((err) => {
  console.error('[LOAD ERROR]', err);
  process.exit(1);
});
