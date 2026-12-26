import js from '@eslint/js';
import svelte from 'eslint-plugin-svelte';
import globals from 'globals';
import ts from 'typescript-eslint';

const noApp = { group: ['$app/*', '\\#lib', '\\#lib/*'], message: 'packages/ui knows no SvelteKit app. Take the value as a prop.' };
const noIndex = { group: ['**/index.ts', '@logbook/ui'], message: 'Import the component file, so the stage is in the path.' };
const pageOnly = ['fetch', 'location'];
const pageMessage = 'Only a page does this. Take a prop or call a callback prop.';

const stage = (name, group, message) => ({
  files: [`packages/ui/src/${name}/**`],
  ignores: ['**/*.stories.svelte'],
  rules: { 'no-restricted-imports': ['error', { patterns: [noApp, noIndex, { group, message }] }] },
});

const linkWithoutResolve =
  'SvelteElement[name.name="Link"] > SvelteStartTag:not(:has(SvelteAttribute[key.name="external"])) > ' +
  'SvelteAttribute[key.name="href"] > SvelteLiteral:first-child[value=/^\\u002F/]';

export default ts.config(
  { ignores: ['dist/', 'storybook-static/', 'test-results/', 'playwright-report/', '**/.svelte-kit/'] },
  js.configs.recommended,
  ...ts.configs.recommended,
  ...svelte.configs.recommended,
  ...svelte.configs.prettier,
  { languageOptions: { globals: { ...globals.browser, ...globals.node } } },
  { files: ['**/*.svelte', '**/*.svelte.ts'], languageOptions: { parserOptions: { parser: ts.parser } } },
  {
    files: ['packages/ui/src/**'],
    rules: {
      'no-restricted-imports': ['error', { patterns: [noApp] }],
      'no-restricted-globals': ['error', ...pageOnly.map((name) => ({ name, message: pageMessage }))],
      'no-restricted-properties': [
        'error',
        ...['window', 'document', 'globalThis', 'self'].flatMap((object) =>
          pageOnly.map((property) => ({ object, property, message: pageMessage })),
        ),
      ],
    },
  },
  { files: ['packages/ui/src/atoms/Link.svelte'], rules: { 'svelte/no-navigation-without-resolve': 'off' } },
  {
    files: ['apps/**/*.svelte'],
    rules: {
      'no-restricted-syntax': ['error', { selector: linkWithoutResolve, message: 'Use resolve() for the href, or add `external`.' }],
    },
  },
  stage('atoms', ['*.svelte'], 'An atom imports no component.'),
  stage('molecules', ['./*.svelte', '**/molecules/**', '**/organisms/**', '**/templates/**'], 'A molecule imports atoms only.'),
  stage('organisms', ['**/templates/**'], 'An organism imports atoms, molecules and other organisms.'),
);
