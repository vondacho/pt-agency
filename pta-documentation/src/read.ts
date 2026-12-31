import { AstBuilder, GherkinClassicTokenMatcher, Parser } from '@cucumber/gherkin';
import { type Background, type Feature, IdGenerator, type Rule, type Scenario } from '@cucumber/messages';
import { type Capability, PLACES } from './capabilities.ts';

export interface Source { path: string; text: string }
export interface Told { path: string; place: string; title: string; about: string[]; parts: Part[]; scenarios: number; page: string }
/** A rule and its scenarios; without a title, those under no rule. */
export interface Part { title?: string; about: string[]; background?: Background; scenarios: Telling[] }
export interface Telling { scenario: Scenario; anchor: string }
export interface Chapter { title: string; about: string; page: string; features: Told[]; scenarios: number }

/** Each capability with its features. Refuses a feature under none, under two, and one that is not there. */
export function chapters(sources: Source[], capabilities: Capability[]): Chapter[] {
  const wrong: string[] = [];
  const placed = new Map<string, string>();
  const all = capabilities.map(({ title, about, features }) => {
    const folder = slug(title), pages = new Set<string>();
    const told: Told[] = [];
    for (const named of features) {
      const found = sources.filter(({ path }) => path === named || path.startsWith(`${named}/`));
      if (!found.length) wrong.push(`${named}: named under "${title}", but there is no such feature`);
      for (const source of found) {
        if (placed.has(source.path)) wrong.push(`${source.path}: under "${placed.get(source.path)}" and "${title}"`);
        placed.set(source.path, title);
        told.push(read(source, (name, place) => {
          // the same title in two portals: the place tells them apart
          let page = slug(name);
          if (pages.has(page)) page = slug(`${name} ${place}`);
          for (let n = 2; pages.has(page); n++) page = `${slug(name)}-${n}`;
          pages.add(page);
          return `${folder}/${page}.html`;
        }));
      }
    }
    return { title, about, page: `${folder}/index.html`, features: told, scenarios: sum(told) };
  });
  for (const { path } of sources) if (!placed.has(path)) wrong.push(`${path}: under no capability`);
  if (wrong.length) throw new Error(`The features and the capabilities (pta-documentation/src/capabilities.ts) do not match:\n  ${wrong.join('\n  ')}`);
  return all;
}

function read({ path, text }: Source, pageOf: (title: string, place: string) => string): Told {
  let feature: Feature | undefined;
  try {
    feature = new Parser(new AstBuilder(IdGenerator.incrementing()), new GherkinClassicTokenMatcher()).parse(text).feature;
  } catch (e) {
    throw new Error(`${path}: ${(e as Error).message}`);
  }
  if (!feature) throw new Error(`${path}: no feature in it`);
  const place = PLACES[path.split('/')[0]] ?? path.split('/')[0];
  const anchors = new Set<string>();
  const part = ({ children, name, description }: Pick<Rule, 'name' | 'description'> & { children: readonly { background?: Background; scenario?: Scenario }[] }): Part => ({
    title: name || undefined, about: paragraphs(description),
    background: children.find((child) => child.background)?.background,
    scenarios: children.flatMap(({ scenario }) => {
      if (!scenario) return [];
      let anchor = slug(scenario.name) || 'scenario';
      for (let n = 2; anchors.has(anchor); n++) anchor = `${slug(scenario.name)}-${n}`;
      anchors.add(anchor);
      return [{ scenario, anchor }];
    }),
  });
  const alone = part({ name: '', description: '', children: feature.children });
  const parts = [...(alone.scenarios.length || alone.background ? [alone] : []), ...feature.children.flatMap(({ rule }) => rule ? [part(rule)] : [])];
  return { path, place, title: feature.name, about: paragraphs(feature.description), parts, scenarios: parts.reduce((n, { scenarios }) => n + scenarios.length, 0), page: pageOf(feature.name, place) };
}

export const sum = (of: { scenarios: number }[]) => of.reduce((n, { scenarios }) => n + scenarios, 0);
const paragraphs = (description: string) => description.split(/\n\s*\n/).map((p) => p.replace(/\s+/g, ' ').trim()).filter(Boolean);
/** `The client’s space` → `the-client-s-space`: letters any server takes. */
export const slug = (title: string) => title.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');
