// docs/functional, made from every scenario of the repository; with --check, only says whether it is up to date
import { execFileSync } from 'node:child_process';
import { existsSync, readFileSync } from 'node:fs';
import { join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { CAPABILITIES } from './capabilities.ts';
import { pages } from './pages.ts';
import { chapters, sum } from './read.ts';
import { behind, write } from './site.ts';

const root = fileURLToPath(new URL('../..', import.meta.url)), folder = join(root, 'docs/functional');
// those of Git and the new ones, not what a build copies
const paths = execFileSync('git', ['ls-files', '-co', '--exclude-standard', '*.feature'], { cwd: root, encoding: 'utf8' }).split('\n').filter((p) => p && existsSync(join(root, p))).sort();
try {
  const all = chapters(paths.map((path) => ({ path, text: readFileSync(join(root, path), 'utf8') })), CAPABILITIES);
  const site = pages(all);
  if (process.argv.includes('--check')) {
    const late = behind(site, folder);
    if (late.length) throw new Error(`docs/functional is behind the scenarios: run "npm run make -w pta-documentation" and commit it.\n  ${late.join('\n  ')}`);
    console.log('docs/functional is up to date.');
  } else {
    write(site, folder);
    console.log(`docs/functional: ${all.length} capabilities, ${paths.length} features, ${sum(all)} scenarios, ${site.size} files.`);
  }
} catch (e) {
  console.error((e as Error).message);
  process.exitCode = 1;
}
