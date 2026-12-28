import path from 'node:path';
import process from 'node:process';
import tailwindcss from '@tailwindcss/vite';
import type { Plugin, ServerOptions } from 'vite';
import { API_PREFIXES } from './packages/ui/src/paths.ts';

export type AppName = 'www' | 'app' | 'admin';

type AppSettings = {
  hostLabel: 'app.' | 'www.';
  base: '' | `/${string}`;
  fallback: string | undefined;
  portVariable: string;
  notOwnPrefixes: readonly string[];
};

const apps: Record<AppName, AppSettings> = {
  www: { hostLabel: 'www.', base: '', fallback: undefined, portVariable: 'LOGBOOK_PORT_VITE_WWW', notOwnPrefixes: ['login'] },
  app: { hostLabel: 'app.', base: '', fallback: '200.html', portVariable: 'LOGBOOK_PORT_VITE_APP', notOwnPrefixes: ['admin'] },
  admin: { hostLabel: 'app.', base: '/admin', fallback: '200.html', portVariable: 'LOGBOOK_PORT_VITE_ADMIN', notOwnPrefixes: [] },
};

const devVariables = ['LOGBOOK_TLS_DIR', 'LOGBOOK_PORT_APP'];

export function appConfig(name: AppName) {
  const { base, fallback } = apps[name];
  const outDir = path.resolve(import.meta.dirname, 'dist', name);
  return {
    kit: {
      paths: { base, relative: false },
      csp: {
        mode: 'hash' as const,
        directives: {
          'default-src': ['self' as const],
          'script-src': ['self' as const],
          'style-src': ['self' as const],
          'style-src-attr': ['unsafe-inline' as const],
          'img-src': ['self' as const, 'data:' as const],
        },
      },
    },
    adapter: { pages: outDir, assets: outDir, fallback, strict: true, precompress: true },
    tailwind: tailwindcss(),
    devServer: devServer(name),
  };
}

export function isOwnRequest(name: AppName, host: string | undefined, url: string | undefined): boolean {
  const { hostLabel, base, notOwnPrefixes } = apps[name];
  const pathname = (url ?? '/').split(/[?#]/)[0];
  if (!host?.startsWith(hostLabel)) return false;
  if (pathname !== base && !pathname.startsWith(`${base}/`)) return false;
  const first = pathname.slice(base.length).split('/')[1] ?? '';
  return !(API_PREFIXES as readonly string[]).includes(first) && !notOwnPrefixes.includes(first);
}

function devServer(name: AppName): Plugin {
  const missing = [...devVariables, apps[name].portVariable].filter((variable) => !process.env[variable]);
  return {
    name: 'logbook-dev-server',
    apply: 'serve',
    config: () => (missing.length === 0 ? { server: serverOptions(name) } : {}),
    configureServer() {
      if (missing.length > 0) {
        throw new Error(`${missing.join(', ')} not set. Start the dev server with \`mise run app_dev_frontend\`.`);
      }
    },
  };
}

function serverOptions(name: AppName): ServerOptions {
  const tlsDir = process.env.LOGBOOK_TLS_DIR;
  return {
    host: '127.0.0.1',
    port: Number(process.env[apps[name].portVariable]),
    strictPort: true,
    https: { cert: `${tlsDir}/logbook-local.pem`, key: `${tlsDir}/logbook-local-key.pem` },
    fs: { allow: [path.resolve(import.meta.dirname, 'packages')] },
    proxy: {
      '^/': {
        target: `http://127.0.0.1:${process.env.LOGBOOK_PORT_APP}`,
        bypass: (request) => {
          const host = request.headers.host ?? request.headers[':authority']; // HTTP/2 has no Host header
          return isOwnRequest(name, String(host ?? ''), request.url) ? request.url : undefined;
        },
      },
    },
  };
}
