const path = require('path');

exports.config = {
  runner: 'local',
  specs: [path.join(__dirname, 'tests', 'synapse-app-tests.js')],
  maxInstances: 1,
  hostname: process.env.APPIUM_HOST || '127.0.0.1',
  port: Number(process.env.APPIUM_PORT || 4723),
  path: '/',
  capabilities: [
    {
      platformName: 'Android',
      'appium:automationName': 'UiAutomator2',
      'appium:deviceName': process.env.ANDROID_DEVICE_NAME || 'Android Emulator',
      'appium:app': process.env.ANDROID_APP_PATH || path.join(__dirname, '..', 'android', 'app', 'build', 'outputs', 'apk', 'dev', 'debug', 'app-dev-debug.apk'),
      'appium:appPackage': 'com.synapse.app',
      'appium:appActivity': 'com.synapse.app.MainActivity',
      'appium:autoGrantPermissions': true,
      'appium:newCommandTimeout': 120,
    },
  ],
  logLevel: 'warn',
  waitforTimeout: 15000,
  connectionRetryTimeout: 120000,
  connectionRetryCount: 2,
  framework: 'mocha',
  reporters: ['spec'],
  mochaOpts: {
    ui: 'bdd',
    timeout: 90000,
  },
};
