import { defineParams } from '@sveltejs/kit/params';
import { API_PREFIXES } from '@logbook/ui/paths';

const notAppPrefixes: readonly string[] = [...API_PREFIXES, 'admin'];

export const params = defineParams({
  page: (path) => (notAppPrefixes.includes(path.split('/')[0]) ? undefined : path), // `undefined` refuses, `false` would match
});
