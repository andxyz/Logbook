import type { Preview } from '@storybook/sveltekit';
import { create } from 'storybook/theming';
import '../src/app.css';

const surface = getComputedStyle(document.documentElement).getPropertyValue('--color-surface').trim();

export default {
  tags: ['autodocs'],
  parameters: {
    docs: { theme: create({ base: 'dark', appBg: surface, appContentBg: surface, appPreviewBg: surface }) },
  },
} satisfies Preview;
