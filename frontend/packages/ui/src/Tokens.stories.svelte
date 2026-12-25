<script module lang="ts">
  import { defineMeta } from '@storybook/sveltekit';
  import { expect } from 'storybook/test';

  const { Story } = defineMeta({ title: 'Tokens', tags: ['!autodocs'] });
</script>

<script lang="ts">
  function* styleRules(rules: CSSRuleList): Generator<CSSStyleRule> {
    for (const rule of rules) {
      if (rule instanceof CSSStyleRule) yield rule;
      else if (rule instanceof CSSGroupingRule) yield* styleRules(rule.cssRules);
    }
  }

  function readTokens(prefix: string) {
    const root = getComputedStyle(document.documentElement);
    const rules = [...document.styleSheets].flatMap((sheet) => [...styleRules(sheet.cssRules)]);
    const names = rules.filter((rule) => rule.selectorText.includes(':root')).flatMap((rule) => [...rule.style]);
    return [...new Set(names)]
      .filter((name) => name.startsWith(prefix) && !name.endsWith('--line-height'))
      .map((name) => ({ name, value: root.getPropertyValue(name).trim() }));
  }

  const spaces = [1, 2, 3, 4, 6, 8, 12];
  const spacing = parseFloat(getComputedStyle(document.documentElement).getPropertyValue('--spacing'));
</script>

{#snippet row(name: string, value: string)}
  <dt><code>{name}</code></dt>
  <dd style:color="var(--color-on-surface-muted)"><code>{value}</code></dd>
{/snippet}

<Story name="Colors" asChild>
  <dl class="tokens">
    {#each readTokens('--color-') as { name, value } (name)}
      <div class="swatch" style:background="var({name})"></div>
      {@render row(name, value)}
    {/each}
  </dl>
</Story>

<Story name="Type" asChild>
  <dl class="tokens">
    {#each readTokens('--font-').filter(({ name }) => !name.includes('weight')) as { name, value } (name)}
      <div style:font-family="var({name})">Logbook 0123</div>
      {@render row(name, value)}
    {/each}
    {#each readTokens('--text-') as { name, value } (name)}
      <div style:font-size="var({name})" style:line-height="var({name}--line-height)">Logbook</div>
      {@render row(name, value)}
    {/each}
  </dl>
</Story>

<Story name="Space" asChild>
  <dl class="tokens">
    {#each spaces as space (space)}
      <div class="bar" style:width="calc(var(--spacing) * {space})"></div>
      {@render row(`${space}`, `${space * spacing}rem`)}
    {/each}
  </dl>
</Story>

<Story name="Radius" asChild>
  <dl class="tokens">
    {#each readTokens('--radius-') as { name, value } (name)}
      <div class="swatch" style:border-radius="var({name})"></div>
      {@render row(name, value)}
    {/each}
  </dl>
</Story>

<Story
  name="Focus ring"
  asChild
  play={async ({ canvas, userEvent }) => {
    await userEvent.tab();
    const button = canvas.getByRole('button');
    await expect(button).toHaveFocus();
    await expect(getComputedStyle(button).outlineStyle).toBe('solid');
  }}
>
  <button type="button">The keyboard reached this button</button>
</Story>

<style>
  .tokens {
    display: grid;
    grid-template-columns: auto auto 1fr;
    gap: 0.75rem 1.5rem;
    align-items: center;
  }

  .swatch {
    width: 4rem;
    height: 2.5rem;
    border: 1px solid var(--color-border);
  }

  .bar {
    height: 1rem;
    background: var(--color-accent);
  }
</style>
