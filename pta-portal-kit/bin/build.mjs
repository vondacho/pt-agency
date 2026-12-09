#!/usr/bin/env node
// A portal's server in one file (dist/server.mjs), its dependencies and pta-portal-kit included: the image needs
// nothing but Node and the SPA's build. Usage, from the portal's folder: pta-portal-build.
import { build } from 'esbuild';

await build({
  entryPoints: ['src/main.ts'],
  outfile: 'dist/server.mjs',
  bundle: true,
  platform: 'node',
  format: 'esm',
  target: 'node24',
  sourcemap: true,
  legalComments: 'none',
  // the CommonJS packages bundled (express...) require Node's own modules
  banner: { js: "import { createRequire } from 'node:module'; const require = createRequire(import.meta.url);" },
  logLevel: 'info',
});
