import type { DataTable, DocString, Step, TableRow } from '@cucumber/messages';
import { readFileSync } from 'node:fs';
import type { Chapter, Part, Telling, Told } from './read.ts';
import { sum } from './read.ts';

const REPOSITORY = 'https://github.com/vondacho/pt-agency/blob/main/';
const here = (file: string) => readFileSync(new URL(file, import.meta.url), 'utf8');
const plain = (text: string) => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
const count = (n: number, what: string) => `${n} ${n === 1 ? what : what.replace(/y$/, 'ie') + 's'}`;

/** The whole site: each file's address in it, and what it holds. */
export function pages(chapters: Chapter[]): Map<string, string> {
  const site = new Map<string, string>([['style.css', here('style.css')], ['script.js', here('script.js')]]);
  site.set('index.html', overview(chapters));
  site.set('features.html', features(chapters));
  site.set('scenarios.html', scenarios(chapters));
  for (const chapter of chapters) {
    site.set(chapter.page, capability(chapter));
    for (const told of chapter.features) site.set(told.page, feature(chapter, told));
  }
  return site;
}

type Tab = 'index.html' | 'features.html' | 'scenarios.html';
const TABS: [Tab, string][] = [['index.html', 'Capabilities'], ['features.html', 'Features'], ['scenarios.html', 'Scenarios']];

/** A page, whose links are all relative: it opens from a disk as from any folder of a web server. */
function page({ title, tab, up = '', path = [], main }: { title: string; tab: Tab; up?: string; path?: [string, string?][]; main: string }): string {
  const crumbs = path.length ? `<nav class="crumbs" aria-label="Where this page is"><ol><li><a href="${up}index.html">Home</a></li>${path.map(([name, to]) =>
    `<li>${to ? `<a href="${up}${to}">${plain(name)}</a>` : `<span aria-current="page">${plain(name)}</span>`}</li>`).join('')}</ol></nav>` : '';
  return `<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${plain(title)} · Operhythm, functional documentation</title>
<link rel="stylesheet" href="${up}style.css">
</head>
<body>
<header>
  <a class="brand" href="${up}index.html"><b>Operhythm</b> <span>Functional documentation</span></a>
  <nav class="tabs" aria-label="The documentation"><ul>${TABS.map(([to, name]) => `<li><a href="${up}${to}"${to === tab ? ' class="is-here"' : ''}>${name}</a></li>`).join('')}</ul></nav>
</header>
${crumbs}
<main>
${main}
</main>
<footer>Made from the scenarios the platform is tested with. Do not edit: <code>npm run make -w pta-documentation</code></footer>
<script src="${up}script.js"></script>
</body>
</html>
`;
}

const badge = (told: Told) => `<span class="place">${plain(told.place)}</span>`;
const about = (paragraphs: string[]) => paragraphs.map((p) => `<p class="about">${plain(p)}</p>`).join('');

function overview(chapters: Chapter[]): string {
  const features = chapters.reduce((n, chapter) => n + chapter.features.length, 0);
  return page({ title: 'Capabilities', tab: 'index.html', main: `<h1>What Operhythm does</h1>
<p class="about">Every behaviour of the platform, told by the scenarios it is tested with: by capability, then by feature.</p>
<ul class="figures"><li><b>${chapters.length}</b> capabilities</li><li><b>${features}</b> features</li><li><b>${sum(chapters)}</b> scenarios</li></ul>
<table class="list"><thead><tr><th scope="col">Capability</th><th scope="col" class="n">Features</th><th scope="col" class="n">Scenarios</th></tr></thead><tbody>
${chapters.map((c) => `<tr><td><a href="${c.page}">${plain(c.title)}</a><p>${plain(c.about)}</p></td><td class="n">${c.features.length}</td><td class="n">${c.scenarios}</td></tr>`).join('\n')}
</tbody></table>` });
}

function capability(chapter: Chapter): string {
  return page({ title: chapter.title, tab: 'index.html', up: '../', path: [[chapter.title]], main: `<p class="kind">Capability</p><h1>${plain(chapter.title)}</h1>
<p class="about">${plain(chapter.about)}</p>
<table class="list"><thead><tr><th scope="col">Feature</th><th scope="col">Where</th><th scope="col" class="n">Scenarios</th></tr></thead><tbody>
${chapter.features.map((f) => `<tr><td><a href="../${f.page}">${plain(f.title)}</a>${f.about.map((p) => `<p>${plain(p)}</p>`).join('')}</td><td>${badge(f)}</td><td class="n">${f.scenarios}</td></tr>`).join('\n')}
</tbody></table>` });
}

/** The tree: capabilities, features, rules and scenarios. */
function features(chapters: Chapter[]): string {
  const leaf = (told: Told) => ({ scenario, anchor }: Telling) => `<li><a href="${told.page}#${anchor}">${plain(scenario.name)}</a></li>`;
  return page({ title: 'Features', tab: 'features.html', main: `<h1>Features</h1>
<p class="tools"><button type="button" data-open>Open all</button> <button type="button" data-close>Close all</button></p>
<div class="tree">${chapters.map((c) => `<details open><summary><b>${plain(c.title)}</b> <span class="how-many">${count(c.features.length, 'feature')}, ${count(c.scenarios, 'scenario')}</span></summary>
${c.features.map((f) => `<details><summary>${plain(f.title)} ${badge(f)} <span class="how-many">${count(f.scenarios, 'scenario')}</span></summary>
<p><a href="${f.page}">Read this feature</a></p>
${f.parts.map((p) => `${p.title ? `<p class="rule">${plain(p.title)}</p>` : ''}<ul>${p.scenarios.map(leaf(f)).join('')}</ul>`).join('\n')}</details>`).join('\n')}</details>`).join('\n')}</div>` });
}

function scenarios(chapters: Chapter[]): string {
  const rows = chapters.flatMap((c) => c.features.flatMap((f) => f.parts.flatMap((p) => p.scenarios.map(({ scenario, anchor }) => {
    const said = [p.title, ...scenario.steps.map(({ text }) => text)].filter(Boolean).join(' ');
    return `<tr data-said="${plain(said)}"><td><a href="${f.page}#${anchor}">${plain(scenario.name)}</a></td><td><a href="${f.page}">${plain(f.title)}</a> ${badge(f)}</td><td><a href="${c.page}">${plain(c.title)}</a></td></tr>`;
  }))));
  return page({ title: 'Scenarios', tab: 'scenarios.html', main: `<h1>Scenarios</h1>
<p class="tools"><label for="wanted">Find</label> <input id="wanted" type="search" placeholder="waiting list, refund, Alice…" autocomplete="off"> <output for="wanted" aria-live="polite">${count(rows.length, 'scenario')}</output></p>
<table class="list" id="scenarios"><thead><tr><th scope="col">Scenario</th><th scope="col">Feature</th><th scope="col">Capability</th></tr></thead><tbody>
${rows.join('\n')}
</tbody></table>` });
}

function feature(chapter: Chapter, told: Told): string {
  const inside = told.parts.length > 1 || told.scenarios > 1 ? `<nav class="inside" aria-label="In this feature"><h2>In this feature</h2>${told.parts.map((p) =>
    `${p.title ? `<p>${plain(p.title)}</p>` : ''}<ul>${p.scenarios.map(({ scenario, anchor }) => `<li><a href="#${anchor}">${plain(scenario.name)}</a></li>`).join('')}</ul>`).join('')}</nav>` : '';
  return page({ title: told.title, tab: 'features.html', up: '../', path: [[chapter.title, chapter.page], [told.title]], main: `<p class="kind">Feature ${badge(told)}</p><h1>${plain(told.title)}</h1>
${about(told.about)}
<div class="feature">${inside}
<div class="parts">${told.parts.map(rule).join('\n')}
<p class="source">From <a href="${REPOSITORY}${told.path}">${plain(told.path)}</a></p></div></div>` });
}

function rule(part: Part): string {
  const background = part.background ? `<section class="scenario background"><h3>${plain(part.background.name || 'Before each scenario')}</h3>${steps(part.background.steps)}</section>` : '';
  return `<section class="part">${part.title ? `<h2><span>Rule</span> ${plain(part.title)}</h2>${about(part.about)}` : ''}${background}
${part.scenarios.map(({ scenario, anchor }) => `<section class="scenario" id="${anchor}"><h3><a href="#${anchor}">${plain(scenario.name)}</a></h3>${about(scenario.description ? [scenario.description.replace(/\s+/g, ' ').trim()] : [])}
${steps(scenario.steps, scenario.examples.length > 0)}${scenario.examples.map((e) => `<div class="examples"><h4>${plain(e.name || 'Examples')}</h4>${about(e.description ? [e.description.replace(/\s+/g, ' ').trim()] : [])}${table(e.tableHeader ? [e.tableHeader, ...e.tableBody] : e.tableBody, true)}</div>`).join('')}</section>`).join('\n')}</section>`;
}

function steps(all: readonly Step[], outline = false): string {
  const said = (text: string) => outline ? plain(text).replace(/&lt;(.+?)&gt;/g, '<var>$1</var>') : plain(text);
  return `<ol class="steps">${all.map(({ keyword, text, dataTable, docString }) =>
    `<li><p><b>${plain(keyword.trim())}</b> ${said(text)}</p>${dataTable ? table((dataTable as DataTable).rows) : ''}${docString ? `<pre>${plain((docString as DocString).content)}</pre>` : ''}</li>`).join('')}</ol>`;
}

function table(rows: readonly TableRow[], headed = false): string {
  const cells = (row: TableRow, tag: string) => `<tr>${row.cells.map(({ value }) => `<${tag}>${plain(value)}</${tag}>`).join('')}</tr>`;
  const [first, ...others] = rows;
  return `<div class="wide" tabindex="0"><table class="data">${headed && first ? `<thead>${cells(first, 'th')}</thead><tbody>${others.map((r) => cells(r, 'td')).join('')}</tbody>` : `<tbody>${rows.map((r) => cells(r, 'td')).join('')}</tbody>`}</table></div>`;
}
