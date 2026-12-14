import { existsSync, readdirSync, readFileSync, statSync } from 'node:fs';
import path from 'node:path';
import process from 'node:process';

const root = path.resolve(import.meta.dirname, '..');
const budget = JSON.parse(readFileSync(path.join(root, 'bundle-budget.json'), 'utf8'));
const bytes = (count) => `${count.toLocaleString('en-US')} bytes`;
let failed = false;

for (const [app, limit] of Object.entries(budget)) {
  const dir = path.join(root, 'dist', app, '_app', 'immutable');
  if (!existsSync(dir)) {
    console.error(`${app}: no build in ${dir}. Run \`mise run app_frontend_build\`.`);
    failed = true;
    continue;
  }
  const files = readdirSync(dir, { recursive: true, encoding: 'utf8' }).filter((file) => /\.(js|css)$/.test(file));
  const sizes = files.map((file) => {
    const copy = path.join(dir, `${file}.gz`);
    if (!existsSync(copy)) {
      console.error(`${app}: ${file} has no .gz copy. The build must run with precompress.`);
      failed = true;
      return { file, size: 0 };
    }
    return { file, size: statSync(copy).size };
  });
  const total = sizes.reduce((sum, { size }) => sum + size, 0);
  const over = total > limit;
  console.log(
    `${app.padEnd(6)} ${bytes(total).padStart(13)} of ${bytes(limit)} with gzip, in ${files.length} files${over ? '  OVER' : ''}`,
  );
  if (over) {
    failed = true;
    for (const { file, size } of sizes.toSorted((a, b) => b.size - a.size).slice(0, 5)) {
      console.log(`       ${bytes(size).padStart(13)}  ${file}`);
    }
  }
}

if (failed) {
  console.error(
    'An app is over its budget in frontend/bundle-budget.json. Make the app smaller, or raise the budget in a commit that says why.',
  );
  process.exit(1);
}
