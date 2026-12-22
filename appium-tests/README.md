# SYNAPSE Appium Android E2E Tests

Appium (UiAutomator2 / WebdriverIO) E2E test suite for the SYNAPSE Android application (`com.synapse.app`), mapped to the actual Jetpack Compose screens and `testTag`s, with a 300-test-case Excel report (`reports/appium-test-report.xlsx`).

## Setup & Run

```bash
cd appium-tests
npm install
npx appium driver install uiautomator2
# Start Appium server in another terminal: npx appium --port 4723
ANDROID_APP_PATH=../android/app/build/outputs/apk/dev/debug/app-dev-debug.apk npm test
```

## Outputs

- `reports/appium-results.json` — Raw results and 300-case catalog
- `reports/appium-test-report.xlsx` — Excel workbook with `Summary` and `Test Cases (300)` sheets
