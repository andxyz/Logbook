import type { Preview } from '@storybook/sveltekit';
import { create } from 'storybook/theming';
import './preview.css';

const surface = getComputedStyle(document.documentElement).getPropertyValue('--color-surface').trim();

export default {
  tags: ['autodocs'],
  parameters: {
    a11y: { test: 'error' },
    docs: { theme: create({ base: 'dark', appBg: surface, appContentBg: surface, appPreviewBg: surface }) },
  },
} satisfies Preview;
