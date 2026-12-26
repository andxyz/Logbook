import { readFileSync } from 'node:fs';
import process from 'node:process';
import { AxeBuilder } from '@axe-core/playwright';
import { expect, test, type Page } from '@playwright/test';

type Entry = { type: string; id: string; title: string; name: string; tags?: string[] };
type Preview = { currentRender?: { phase?: string } };

const index = JSON.parse(readFileSync(new URL('../storybook-static/index.json', import.meta.url), 'utf8'));
const stories = Object.values(index.entries as Record<string, Entry>).filter(({ type }) => type === 'story');

async function open(page: Page, id: string) {
  await page.goto(`/iframe.html?id=${id}&viewMode=story`);
  const phase = () => (globalThis as { __STORYBOOK_PREVIEW__?: Preview }).__STORYBOOK_PREVIEW__?.currentRender?.phase;
  await expect.poll(() => page.evaluate(phase), { message: 'the story and its play function end' }).toBe('finished');
}

test('the build has stories', () => {
  expect(stories.length).toBeGreaterThan(0);
});

for (const { id, title, name, tags } of stories) {
  test.describe(`${title}, ${name}`, () => {
    test('has the same accessibility tree, no violation and no sideways scroll', async ({ page }) => {
      await open(page, id);
      await expect(page.locator('#storybook-root')).toMatchAriaSnapshot({ name: `${id}.aria.yml` });
      expect((await new AxeBuilder({ page }).include('#storybook-root').analyze()).violations).toEqual([]);
      const { scrollWidth, clientWidth } = await page.evaluate(() => {
        const { scrollWidth, clientWidth } = document.documentElement;
        return { scrollWidth, clientWidth };
      });
      expect(scrollWidth).toBeLessThanOrEqual(clientWidth);
    });

    test('has no animation with reduced motion', async ({ page }) => {
      await page.emulateMedia({ reducedMotion: 'reduce' });
      await open(page, id);
      expect(await page.evaluate(() => document.getAnimations().length)).toBe(0);
    });

    test('has the same look', async ({ page }) => {
      test.skip(process.platform !== 'darwin', 'The screenshots are from macOS, and each system draws text in its own way');
      await open(page, id);
      await expect(page).toHaveScreenshot(`${id}.png`, { fullPage: true });
    });

    if (tags?.includes('forced-colors')) {
      test('has the same look when the system forces its colors', async ({ page }) => {
        test.skip(process.platform !== 'darwin', 'The screenshots are from macOS, and each system draws text in its own way');
        await page.emulateMedia({ forcedColors: 'active' });
        await open(page, id);
        await expect(page).toHaveScreenshot(`${id}-forced-colors.png`, { fullPage: true });
      });
    }
  });
}
