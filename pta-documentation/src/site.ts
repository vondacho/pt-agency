import { existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, sep } from 'node:path';

/** What a folder holds, all of it made by us. */
function held(folder: string): Map<string, string> {
  if (!existsSync(folder)) return new Map();
  return new Map(readdirSync(folder, { recursive: true, withFileTypes: true }).filter((f) => f.isFile()).map((f) => {
    const path = join(f.parentPath, f.name);
    return [path.slice(folder.length + 1).split(sep).join('/'), readFileSync(path, 'utf8')];
  }));
}

/** Puts the site in the folder, instead of the one before. */
export function write(site: Map<string, string>, folder: string): void {
  rmSync(folder, { recursive: true, force: true });
  for (const [path, text] of site) {
    mkdirSync(dirname(join(folder, path)), { recursive: true });
    writeFileSync(join(folder, path), text);
  }
}

/** The files of the folder that are not what the scenarios say now. */
export function behind(site: Map<string, string>, folder: string): string[] {
  const there = held(folder);
  return [...new Set([...site.keys(), ...there.keys()])].filter((path) => site.get(path) !== there.get(path)).sort();
}
