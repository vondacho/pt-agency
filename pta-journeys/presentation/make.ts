import { readFileSync, rmSync, writeFileSync } from 'node:fs';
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

/**
 * The journeys of an album, as one HTML file which needs nothing else. None when one of them did not reach its end; nor is
 * the one made before left in its place.
 */
export async function makePresentation(album: string, file: string, on = new Date()): Promise<boolean> {
  rmSync(file, { force: true });
  const stories = Album.read(album);
  if (!stories.length || stories.some((story) => !story.passed)) return false;

  const slides: string[] = [];
  const slide = (kind: string, title: string, inside: string) =>
    slides.push(`<section class="slide" data-kind="${kind}" id="slide-${slides.length + 1}" aria-label="${title}">${inside}</section>`);
  // where each story begins: after the cover, and those before with their title page
  const starts = stories.map((_, i) => 2 + stories.slice(0, i).reduce((sum, story) => sum + 1 + shown(story).length, 0));

  slide('cover', 'Operhythm', `<div class="words"><h1>Operhythm at work,<br>on the real screens</h1>
    <ol>${stories.map((story, i) => `<li><a href="#${starts[i]}">${plain(story.title)}</a></li>`).join('')}</ol></div>`);
  stories.forEach((story, i) => {
    slide('story', plain(story.title), `<div class="words"><p class="number" aria-hidden="true">${i + 1}</p><h2>${plain(story.title)}</h2>
      <p class="introduction">${plain(story.introduction)}</p></div>`);
    for (const { text, pictures } of shown(story)) {
      const [first] = pictures;
      const moments = pictures.length > 1 ? `<ol class="moments" aria-hidden="true">${'<li></li>'.repeat(pictures.length)}</ol>` : '';
      slide('sentence', sentence(text), `<div class="told"><p class="of">${plain(story.title)}</p><h2>${sentence(text).replace(/[\w]+-[\w]+/g, '<span>$&</span>')}</h2>
        <p class="who"><b>${plain(first.who)}</b><span>${plain(first.role)}</span></p>${moments}</div>
        <div class="pictures">${pictures.map((picture) => figure(picture, text, album)).join('')}</div>`);
    }
  });
  slide('end', 'About these pictures', `<div class="words"><h2>Taken by the tests themselves</h2>
    <p class="introduction">The platform’s own tests play these stories, and took these pictures on ${new Intl.DateTimeFormat('en-GB', { dateStyle: 'long' }).format(on)}: each story was played to its end, on
    the real screens.</p><p class="introduction">The people are made up, and so are their addresses; the payment is simulated.</p><p><a href="#1">Back to the stories</a></p></div>`);

  // a function: the text may hold what replace() takes for its own, such as $&
  const page = here('page.html').replace('/* style */', () => here('page.css')).replace('/* script */', () => here('page.js')).replace('<!-- slides -->', () => slides.join('\n'));
  writeFileSync(file, page);
  return true;
}

/** The sentences that have something to show. */
const shown = (story: Story) => story.sentences.filter(({ pictures }) => pictures.length);

function figure({ file, place, moment }: Picture, text: string, album: string): string {
  const image = readFileSync(join(album, file)).toString('base64');
  const alt = `${sentence(text)} (${[moment && plain(moment), PLACES[place]].filter(Boolean).join(', ')})`;
  return `<figure data-place="${place}"><figcaption><span class="place">${PLACES[place]}</span>${moment ? `<span class="moment">${plain(moment)}</span>` : ''}</figcaption>
    <button type="button" title="Larger"><img src="data:image/jpeg;base64,${image}" alt="${alt}"></button></figure>`;
}
