import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';
import { appConfig } from '../../vite.shared.ts';

const app = appConfig('app');

export default defineConfig({
  plugins: [app.tailwind, sveltekit({ ...app.kit, adapter: adapter(app.adapter) }), app.devServer],
});
