import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE_URL = (__ENV.BASE_URL || 'http://127.0.0.1:8000').replace(/\/+$/, '');

export const options = {
  vus: Number(__ENV.VUS || 100),
  duration: __ENV.DURATION || '1m',
  thresholds: {
    http_req_failed: ['rate<0.05'],
    http_req_duration: ['p(95)<1500'],
  },
};

export default function () {
  const healthRes = http.get(`${BASE_URL}/health`);
  check(healthRes, {
    'health status is 200': (r) => r.status === 200,
    'health reports ok': (r) => r.body && r.body.includes('ok'),
  });

  const modelsRes = http.get(`${BASE_URL}/api/models`);
  check(modelsRes, {
    'models status is 200': (r) => r.status === 200,
    'models lists engines': (r) => r.body && r.body.includes('engines'),
  });

  sleep(0.2);
}

export function handleSummary(data) {
  return {
    'load-tests/reports/k6-summary.json': JSON.stringify(data, null, 2),
  };
}
