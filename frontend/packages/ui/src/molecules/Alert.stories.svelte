<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';
  import Alert from './Alert.svelte';

  const { Story } = defineMeta({
    title: 'Molecules/Alert',
    component: Alert,
    play: async ({ args, canvas }) => {
      await expect(canvas.queryAllByRole('alert')).toHaveLength(args.tone === 'info' ? 0 : 1);
    },
  });
</script>

<Story name="Danger">The sign-out did not work. Try again.</Story>
<Story name="Danger, with a code" args={{ code: 'error=login_failed' }}>The sign-in did not work. Try again.</Story>
<Story name="Info" args={{ tone: 'info' }}>This logbook is read-only.</Story>
<Story name="Long text" args={{ code: 'error=account_not_allowed_0123456789_0123456789_0123456789' }}>
  This Google account cannot use Logbook. Use your @example.com account. If you did, ask an administrator of
  Donaudampfschifffahrtsgesellschaftskapitänsmützenabzeichen.
</Story>
