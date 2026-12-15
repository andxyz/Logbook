import process from 'node:process';
import { defineConfig, devices } from '@playwright/test';

if (!process.env.LOGBOOK_URL_APP || !process.env.LOGBOOK_URL_WWW) {
  throw new Error('LOGBOOK_URL_APP or LOGBOOK_URL_WWW is not set. Run the test with `mise run test_browser`.');
}

export default defineConfig({
  testDir: 'e2e',
  forbidOnly: true,
  reporter: 'list',
  use: { baseURL: process.env.LOGBOOK_URL_APP },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
