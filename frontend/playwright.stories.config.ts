import process from 'node:process';
import { defineConfig, devices } from '@playwright/test';

const port = process.env.LOGBOOK_PORT_STORYBOOK_TEST;
if (!port) {
  throw new Error('LOGBOOK_PORT_STORYBOOK_TEST is not set. Run the test with `mise run test_frontend_snapshots`.');
}

const baseURL = `http://127.0.0.1:${port}`;
const chromium = (width: number) => ({
  name: `chromium-${width}`,
  use: { ...devices['Desktop Chrome'], viewport: { width, height: 720 } },
});

export default defineConfig({
  testDir: 'e2e-stories',
  forbidOnly: true,
  fullyParallel: true,
  reporter: 'list',
  expect: { toMatchAriaSnapshot: { children: 'deep-equal' } },
  use: { baseURL },
  projects: [chromium(320), chromium(1280)],
  webServer: {
    command: `vite preview --outDir storybook-static --host 127.0.0.1 --port ${port} --strictPort`,
    url: `${baseURL}/index.json`,
    reuseExistingServer: false,
  },
});
