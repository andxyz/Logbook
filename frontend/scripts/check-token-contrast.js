import { readFileSync } from 'node:fs';
import path from 'node:path';
import process from 'node:process';

const file = path.resolve(import.meta.dirname, '../packages/ui/src/theme.css');
const colors = readFileSync(file, 'utf8').matchAll(/--color-([a-z-]+): ([^;]+);/g);
const tokens = Object.fromEntries([...colors].map(([, name, value]) => [name, value]));

const TEXT = 4.5; // WCAG 2.2, 1.4.3
const SHAPE = 3; // WCAG 2.2, 1.4.11
const bothSurfaces = ['surface', 'surface-raised'];
const pairs = [
  { token: 'on-surface', on: bothSurfaces, needs: TEXT },
  { token: 'on-surface-muted', on: bothSurfaces, needs: TEXT },
  { token: 'border', on: bothSurfaces, needs: SHAPE },
  { token: 'accent', on: bothSurfaces, needs: TEXT },
  { token: 'on-accent', on: ['accent'], needs: TEXT },
  { token: 'on-danger-surface', on: ['danger-surface'], needs: TEXT },
  { token: 'danger-icon', on: ['danger-surface'], needs: SHAPE },
  { token: 'focus', on: bothSurfaces, needs: SHAPE },
  { token: 'google-border', on: ['surface', 'google', 'google-hover'], needs: SHAPE },
  { token: 'on-google', on: ['google', 'google-hover'], needs: TEXT },
];

const isHex = (value) => /^#[0-9a-f]{6}$/.test(value ?? '');

function luminance(hex) {
  const [red, green, blue] = [1, 3, 5]
    .map((start) => Number.parseInt(hex.slice(start, start + 2), 16) / 255)
    .map((value) => (value <= 0.04045 ? value / 12.92 : ((value + 0.055) / 1.055) ** 2.4));
  return 0.2126 * red + 0.7152 * green + 0.0722 * blue;
}

function contrast(one, other) {
  const [dark, light] = [luminance(one), luminance(other)].toSorted((a, b) => a - b);
  return (light + 0.05) / (dark + 0.05);
}

const problems = [];
const checked = new Set(pairs.flatMap(({ token, on }) => [token, ...on]));
for (const name of checked) if (!isHex(tokens[name])) problems.push(`--color-${name} is not in theme.css as a color such as #1a2b3c`);
for (const name of Object.keys(tokens)) if (!checked.has(name)) problems.push(`--color-${name} has no pair in check-token-contrast.js`);

for (const { token, on, needs } of pairs) {
  for (const background of on.filter((name) => isHex(tokens[token]) && isHex(tokens[name]))) {
    const ratio = contrast(tokens[token], tokens[background]);
    const text = `--color-${token} on --color-${background}`.padEnd(58) + `${ratio.toFixed(2)}:1, needs ${needs}:1`;
    console.log(text);
    if (ratio < needs) problems.push(text);
  }
}

if (problems.length > 0) {
  console.error(`\nThe theme does not pass the contrast check:\n  ${problems.join('\n  ')}`);
  process.exit(1);
}
