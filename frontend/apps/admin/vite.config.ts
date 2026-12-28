import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { defineConfig } from 'vite';
import { appConfig } from '../../vite.shared.ts';

const admin = appConfig('admin');

export default defineConfig({
  plugins: [admin.tailwind, sveltekit({ ...admin.kit, adapter: adapter(admin.adapter) }), admin.devServer],
});
