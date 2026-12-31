#!/usr/bin/env node
// A portal's server in one file (dist/server.mjs), its dependencies and pta-portal-kit included: the image needs
// nothing but Node and the SPA's build. Usage, from the portal's folder: pta-portal-build.
import { build } from 'esbuild';
import { starts } from './starts.mjs';

await build({
  entryPoints: ['src/main.ts'],
  outfile: 'dist/server.mjs',
  bundle: true,
  platform: 'node',
  format: 'esm',
  target: 'node24',
  sourcemap: true,
  legalComments: 'none',
  // the CommonJS packages bundled (express...) require Node's own modules; under a name of ours, as a package may import
  // createRequire itself (fflate does), and esbuild does not look at the banner
  banner: { js: "import { createRequire as ptaCreateRequire } from 'node:module'; const require = ptaCreateRequire(import.meta.url);" },
  logLevel: 'info',
});

await starts('dist/server.mjs');
console.log('dist/server.mjs starts');
