import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';
import { appConfig } from '../../vite.shared.ts';

const www = appConfig('www');

export default defineConfig({
  plugins: [www.tailwind, sveltekit({ ...www.kit, adapter: adapter(www.adapter) }), www.devServer],
});
