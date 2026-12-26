import path from 'node:path';
import process from 'node:process';
import { storybookTest } from '@storybook/addon-vitest/vitest-plugin';
import { sveltekit } from '@sveltejs/kit/vite';
import { playwright } from '@vitest/browser-playwright';
import { defineConfig } from 'vitest/config';
import { appConfig } from '../../vite.shared.ts';

const app = appConfig('app');
const storybookUrl = `http://localhost:${process.env.LOGBOOK_PORT_STORYBOOK}`;

export default defineConfig({
  test: {
    projects: [
      {
        plugins: [
          app.tailwind,
          sveltekit(app.kit),
          storybookTest({ configDir: path.join(import.meta.dirname, '.storybook'), storybookUrl }),
        ],
        test: {
          name: 'storybook',
          browser: { enabled: true, headless: true, provider: playwright(), instances: [{ browser: 'chromium' }] },
        },
      },
    ],
  },
});
