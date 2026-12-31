import { copyFileSync, mkdirSync, readFileSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { Album, type Picture, type Place, type Story } from '../src/album.ts';

const PLACES: Record<Place, string> = {
  site: 'The site', office: 'The back office', workspace: 'The coach’s workspace', console: 'The platform’s console',
  signIn: 'Signing in', payment: 'Simulated payment', mail: 'E-mail', other: 'The platform',
};

const here = (file: string) => readFileSync(new URL(file, import.meta.url), 'utf8');
const plain = (text: string) => text.replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;').replaceAll('"', '&quot;');
/** A step of a scenario, as a sentence of its own. */
const sentence = (text: string) => plain(text[0].toUpperCase() + text.slice(1));

/** A slide's picture as the page has it, `src` and more: the picture `n` (from 1) of the story `storyNumber` (from 1). */
type Source = (picture: Picture, story: Story, storyNumber: number, n: number) => string;

/**
 * The journeys of an album, as one HTML file which needs nothing else. None when one of them did not reach its end; nor is
 * the one made before left in its place.
 */
export async function makePresentation(album: string, file: string, on = new Date()): Promise<boolean> {
  rmSync(file, { force: true });
  const stories = toldToTheirEnd(album);
  if (!stories) return false;
  const inside: Source = ({ file: picture }) => `data:image/jpeg;base64,${readFileSync(join(album, picture)).toString('base64')}`;
  writeFileSync(file, page(stories, on, inside, `<style>${here('page.css')}</style>`, `<script>${here('page.js')}</script>`));
  return true;
}

/**
 * The same, as a site: a folder to put on any web server, whatever its address there. Its pictures are files, in a folder
 * for each story. None either when a story did not reach its end.
 */
export async function makeSite(album: string, folder: string, on = new Date()): Promise<boolean> {
  rmSync(folder, { recursive: true, force: true });
  const stories = toldToTheirEnd(album);
  if (!stories) return false;
  mkdirSync(folder, { recursive: true });
  const beside: Source = ({ file: picture }, story, storyNumber, n) => {
    const of = `pictures/${two(storyNumber)}-${fileName(story.title)}`, path = `${of}/${two(n)}.jpg`;
    mkdirSync(join(folder, of), { recursive: true });
    copyFileSync(join(album, picture), join(folder, path));
    // fetched when it is about to be shown (page.js), not all at once
    return `${path}" loading="lazy`;
  };
  writeFileSync(join(folder, 'index.html'), page(stories, on, beside, '<link rel="stylesheet" href="style.css">', '<script src="script.js"></script>'));
  writeFileSync(join(folder, 'style.css'), here('page.css'));
  writeFileSync(join(folder, 'script.js'), here('page.js'));
  return true;
}

function toldToTheirEnd(album: string): Story[] | undefined {
  const stories = Album.read(album);
  return stories.length && stories.every((story) => story.passed) ? stories : undefined;
}

const two = (n: number) => String(n).padStart(2, '0');
/** `Nina's first class` → `nina-s-first-class`: letters any server takes. */
const fileName = (title: string) => title.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '');

function page(stories: Story[], on: Date, source: Source, style: string, script: string): string {
  const slides: string[] = [];
  const slide = (kind: string, title: string, inside: string) =>
    slides.push(`<section class="slide" data-kind="${kind}" id="slide-${slides.length + 1}" aria-label="${title}">${inside}</section>`);
  // where each story begins: after the cover, and those before with their title page
  const starts = stories.map((_, i) => 2 + stories.slice(0, i).reduce((sum, story) => sum + 1 + shown(story).length, 0));

  slide('cover', 'Operhythm', `<div class="words"><h1>Operhythm at work,<br>on the real screens</h1>
    <ol>${stories.map((story, i) => `<li><a href="#${starts[i]}">${plain(story.title)}</a></li>`).join('')}</ol></div>`);
  stories.forEach((story, i) => {
    let n = 0;
    slide('story', plain(story.title), `<div class="words"><p class="number" aria-hidden="true">${i + 1}</p><h2>${plain(story.title)}</h2>
      <p class="introduction">${plain(story.introduction)}</p></div>`);
    for (const { text, pictures } of shown(story)) {
      const [first] = pictures;
      const moments = pictures.length > 1 ? `<ol class="moments" aria-hidden="true">${'<li></li>'.repeat(pictures.length)}</ol>` : '';
      slide('sentence', sentence(text), `<div class="told"><p class="of">${plain(story.title)}</p><h2>${sentence(text).replace(/[\w]+-[\w]+/g, '<span>$&</span>')}</h2>
        <p class="who"><b>${plain(first.who)}</b><span>${plain(first.role)}</span></p>${moments}</div>
        <div class="pictures">${pictures.map((picture) => figure(picture, text, source(picture, story, i + 1, ++n))).join('')}</div>`);
    }
  });
  slide('end', 'About these pictures', `<div class="words"><h2>Taken by the tests themselves</h2>
    <p class="introduction">The platform’s own tests play these stories, and took these pictures on ${new Intl.DateTimeFormat('en-GB', { dateStyle: 'long' }).format(on)}: each story was played to its end, on
    the real screens.</p><p class="introduction">The people are made up, and so are their addresses; the payment is simulated.</p><p><a href="#1">Back to the stories</a></p></div>`);

  // a function: the text may hold what replace() takes for its own, such as $&
  return here('page.html').replace('<!-- style -->', () => style).replace('<!-- script -->', () => script).replace('<!-- slides -->', () => slides.join('\n'));
}

/** The sentences that have something to show. */
const shown = (story: Story) => story.sentences.filter(({ pictures }) => pictures.length);

function figure({ place, moment }: Picture, text: string, image: string): string {
  const alt = `${sentence(text)} (${[moment && plain(moment), PLACES[place]].filter(Boolean).join(', ')})`;
  return `<figure data-place="${place}"><figcaption><span class="place">${PLACES[place]}</span>${moment ? `<span class="moment">${plain(moment)}</span>` : ''}</figcaption>
    <button type="button" title="Larger"><img src="${image}" alt="${alt}"></button></figure>`;
}
