# SYNAPSE Selenium E2E Tests

End-to-end Selenium WebDriver test suite for the SYNAPSE web frontend (`frontend/index.html`) with a 300-test-case Excel report (`reports/selenium-test-report.xlsx`).

## Setup & Run

```bash
cd selenium-tests
npm install
# Start backend serving /app/ in another terminal (from backend/):
# uvicorn app:app --host 127.0.0.1 --port 8000
BASE_URL=http://127.0.0.1:8000/app/ npm run test:headless
```

## Outputs

- `reports/selenium-results.json` — Raw execution results and 300-case catalog
- `reports/selenium-test-report.xlsx` — Excel workbook with `Summary` and `Test Cases (300)` sheets
