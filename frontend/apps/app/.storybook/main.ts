import { defineMain } from '@storybook/sveltekit/node';

export default defineMain({
  framework: '@storybook/sveltekit',
  stories: [
    { directory: '../../../packages/ui/src', files: '**/*.@(mdx|stories.svelte)' },
    { directory: '../src/routes', files: '**/*.stories.svelte' },
  ],
  storySorts: [{ order: ['Tokens', 'Atoms', 'Molecules', 'Organisms', 'Templates', 'Pages'] }],
  addons: ['@storybook/addon-docs', '@storybook/addon-a11y', '@storybook/addon-vitest', 'storybook-addon-pseudo-states'],
  core: { disableTelemetry: true },
  viteFinal: (config) => ({
    ...config,
    plugins: config.plugins?.filter((plugin) => !(plugin && 'name' in plugin && plugin.name === 'logbook-dev-server')), // its proxy takes our files
  }),
});
