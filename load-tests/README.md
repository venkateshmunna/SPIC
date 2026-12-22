# SYNAPSE Baseline Load Testing

Tests the backend under normal concurrent load (**100 virtual users** continuously for **1 minute**) against safe, read-only endpoints (`/health`, `/api/models`).

## Option 1: Zero-dependency Node.js runner (default)

```bash
BASE_URL=http://127.0.0.1:8000 VUS=100 DURATION_SEC=60 node load-tests/run-load-test.js
```

## Option 2: k6 runner

```bash
k6 run -e BASE_URL=http://127.0.0.1:8000 -e VUS=100 -e DURATION=1m load-tests/k6-baseline.js
```

## Outputs

- `load-tests/reports/load-test-results.json` — Raw throughput, latency percentiles, status codes, per-second timeline
- `load-tests/reports/load-test-report.xlsx` — Excel workbook with `Summary`, `Endpoint Metrics`, and `Per-Second Timeline`
