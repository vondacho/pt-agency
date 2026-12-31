import { After, AfterAll, Before, BeforeAll, Given, setDefaultTimeout, Then, When } from '@cucumber/cucumber';
import assert from 'node:assert/strict';
import { existsSync, mkdirSync, mkdtempSync, readdirSync, readFileSync, rmSync, statSync, writeFileSync } from 'node:fs';
import { createServer, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { tmpdir } from 'node:os';
import { extname, join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { type Browser, type BrowserContextOptions, chromium, type Page } from 'playwright-core';
import { Album } from '../../../src/album.ts';
import { makePresentation, makeSite } from '../../make.ts';

setDefaultTimeout(30_000);
let browser: Browser;
BeforeAll(async () => { browser = await chromium.launch({ executablePath: process.env.PTA_CHROMIUM || undefined }); });
AfterAll(() => browser?.close());

let folder: string, file: string, site: string, album: Album;
let server: Server | undefined;
/** the browser of who acts in the story; then the one the presentation is opened in */
let screen: Page, shown: Page;
let asked: string[];
Before(async () => {
  folder = mkdtempSync(join(tmpdir(), 'pta-presentation-'));
  file = join(folder, 'journeys.html');
  site = join(folder, 'journeys');
  album = new Album(join(folder, 'album'));
  const context = await browser.newContext({ viewport: { width: 1280, height: 800 }, deviceScaleFactor: 2 });
  // the platform, played: a page which says its address
  await context.route('**', (route) => route.fulfill({ contentType: 'text/html',
    body: `<body style="font:40px sans-serif;background:#def">${new URL(route.request().url()).host}${new URL(route.request().url()).pathname}` }));
  screen = await context.newPage();
});
After(async () => {
  await screen.context().close();
  await shown?.context().close().catch(() => {});
  server?.close();
  server = undefined;
  rmSync(folder, { recursive: true, force: true });
});

const nina = { who: 'Nina', role: 'client' };
const SITE = 'http://fabien-gerard.localhost:8081/shop';
const SENTENCES = [
  { text: 'Nina opens the shop & looks <around>', at: SITE, person: nina, place: 'The site' },
  { text: 'she books a class', at: 'http://fabien-gerard.localhost:8081/sessions', person: nina, place: 'The site' },
  { text: 'Marco finds her in his agenda', at: 'http://fabien-gerard.localhost:8087/agenda', person: { who: 'Marco', role: 'coach' }, place: 'The coach’s workspace' },
];

async function story(title: string, sentences = SENTENCES, passed = true): Promise<void> {
  album.begin({ title, introduction: `What ${title} is about.` });
  for (const { text, at, person } of sentences) {
    album.sentence(text);
    await screen.goto(at);
    await album.picture(screen, person);
  }
  album.end(passed);
}
async function open(options: BrowserContextOptions = { viewport: { width: 1440, height: 810 } }, address = pathToFileURL(file).href): Promise<void> {
  const context = await browser.newContext(options);
  asked = [];
  context.on('request', (request) => { if (!/^(file|data|blob):/.test(request.url())) asked.push(request.url()); });
  shown = await context.newPage();
  await shown.goto(address);
}
const make = () => makePresentation(album.folder, file);
const slides = () => shown.locator('section.slide');
const current = () => shown.locator('section.slide.is-shown');
const pictureShown = () => current().locator('figure.is-shown img');

Given('a story of three sentences, played to its end', () => story('Nina comes'));
When('the presentation is made', async () => { if (await make()) await open(); });
Then("it has a cover, the story's title page, three slides and an end page", async () => {
  assert.deepEqual(await slides().evaluateAll((all) => all.map((s) => (s as HTMLElement).dataset.kind)), ['cover', 'story', 'sentence', 'sentence', 'sentence', 'end']);
  assert.match(await slides().nth(1).textContent() ?? '', /Nina comes[^]*What Nina comes is about\./);
});
Then('each slide has its sentence, its picture, who acts and where', async () => {
  const told = shown.locator('section[data-kind=sentence]');
  for (const [i, { text, person, place }] of SENTENCES.entries()) {
    const slide = told.nth(i);
    assert.equal(await slide.locator('h2').textContent(), text[0].toUpperCase() + text.slice(1));
    assert.equal(await slide.locator('.who').textContent(), `${person.who}${person.role}`);
    assert.equal(await slide.locator('figure .place').textContent(), place);
    // twice the resolution of the screen it was taken on
    assert.equal(await slide.locator('img').evaluate((img: HTMLImageElement) => img.decode().then(() => img.naturalWidth)), 2560);
  }
});

Given('a sentence during which three pictures were taken', async () => {
  album.begin({ title: 'Sofia opens', introduction: '' });
  album.sentence('Sofia adds a coach, a venue and a class');
  for (const what of ['The coach', 'The venue', 'The class']) {
    await screen.goto(`http://nord.localhost:8085/${what.slice(4)}`);
    await album.picture(screen, { who: 'Sofia', role: 'owner' }, { moment: what });
  }
  album.end(true);
});
Then('its slide shows them one after the other', async () => {
  await shown.goto(`${pathToFileURL(file).href}#3`);
  for (const what of ['The coach', 'The venue', 'The class']) {
    assert.equal(await current().locator('figure.is-shown .moment').textContent(), what);
    assert.equal(await current().locator('figure.is-shown').count(), 1);
    assert.equal(await current().getAttribute('data-kind'), 'sentence');
    await shown.keyboard.press('ArrowRight');
  }
  assert.equal(await current().getAttribute('data-kind'), 'end');
});

Given('someone in the story reads an e-mail', async () => {
  album.begin({ title: 'Alice invites Paul', introduction: '' });
  album.sentence('Paul gets an e-mail in French');
  await album.mail(browser, { who: 'Paul', role: 'client' }, {
    subject: '=?UTF-8?Q?Alice_vous_invite_=C3=A0_une_s=C3=A9ance?=',
    mimeMessage: ['From: Fabien =?UTF-8?Q?G=C3=A9rard?= <no-reply@example.ch>', 'To: paul@example.ch', 'Content-Type: multipart/alternative; boundary="b1"', '', '--b1',
      'Content-Type: text/plain; charset=UTF-8', '', 'Bonjour', '--b1', 'Content-Type: text/html; charset=UTF-8', 'Content-Transfer-Encoding: quoted-printable', '',
      '<p id=3D"hello">Une s=C3=A9ance offerte</p>', '--b1--', ''].join('\r\n'),
  });
  album.end(true);
});
Then('its slide shows the e-mail as they read it', async () => {
  const slide = shown.locator('section[data-kind=sentence]');
  assert.equal(await slide.locator('.who').textContent(), 'Paulclient');
  assert.equal(await slide.locator('.place').textContent(), 'E-mail');
  assert.equal(await slide.locator('.moment').textContent(), 'Alice vous invite à une séance');
  assert.match(album.lastMail, /Une séance offerte/);
  assert.match(album.lastMail, /Fabien Gérard/);
  assert.doesNotMatch(album.lastMail, /Bonjour/);
});

Given('a scenario is added to the journeys', async () => { await story('Nina comes'); await story('A new one'); });
Then('it is in the presentation, with nothing else to write', async () => {
  assert.deepEqual(await shown.locator('section[data-kind=story] h2').allTextContents(), ['Nina comes', 'A new one']);
  // and on the cover, which leads to it
  await shown.locator('section[data-kind=cover] a', { hasText: 'A new one' }).click();
  assert.equal(await current().locator('h2').textContent(), 'A new one');
});

Given('a presentation of a story', async () => { await story('Nina comes'); await make(); });
When('the file is opened on a computer that is offline', () => open({ offline: true }));
Then('every picture is there, and nothing was asked from the Internet', async () => {
  const widths = await shown.locator('img').evaluateAll((all) => Promise.all(all.map((img) => (img as HTMLImageElement).decode().then(() => (img as HTMLImageElement).naturalWidth))));
  assert.equal(widths.length, 3);
  assert.ok(widths.every((w) => w > 0));
  assert.deepEqual(asked, []);
});

When('the presenter presses the right arrow', async () => { await open(); await shown.keyboard.press('ArrowRight'); });
Then('the next slide is shown, and its address can be shared', async () => {
  assert.equal(await current().getAttribute('data-kind'), 'story');
  await shown.keyboard.press('ArrowRight');
  const address = shown.url(), said = await current().locator('h2').textContent();
  await shown.goto('about:blank');
  await shown.goto(address);
  assert.equal(await current().locator('h2').textContent(), said);
  await shown.keyboard.press('ArrowLeft');
  assert.equal(await current().getAttribute('data-kind'), 'story');
});

When('it is opened on a phone', async () => {
  await open({ viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true });
  await shown.goto(`${pathToFileURL(file).href}#3`);
});
Then('the sentence and its picture fit the screen, and a swipe goes on', async () => {
  assert.ok(await shown.evaluate(() => document.documentElement.scrollWidth <= innerWidth), 'wider than the phone');
  for (const part of [current().locator('h2'), pictureShown()]) {
    const box = (await part.boundingBox())!;
    assert.ok(box.x >= 0 && box.x + box.width <= 390 && box.y >= 0 && box.y + box.height <= 844, JSON.stringify(box));
  }
  const touch = await shown.context().newCDPSession(shown);
  await touch.send('Input.dispatchTouchEvent', { type: 'touchStart', touchPoints: [{ x: 330, y: 600 }] });
  await touch.send('Input.dispatchTouchEvent', { type: 'touchMove', touchPoints: [{ x: 80, y: 610 }] });
  await touch.send('Input.dispatchTouchEvent', { type: 'touchEnd', touchPoints: [] });
  await shown.waitForURL(/#4$/);
});

let paper = '';
When('it is printed', async () => { await open(); paper = (await shown.pdf({ preferCSSPageSize: true, printBackground: true })).toString('latin1'); });
Then('each slide has its page', () => { assert.equal(paper.match(/\/Type\s*\/Page\b/g)?.length, 6); });

When('it is opened', () => open());
Then('each picture is described by its sentence, and everything is reached with the keyboard', async () => {
  assert.deepEqual(await shown.locator('img').evaluateAll((all) => all.map((img) => (img as HTMLImageElement).alt)),
    SENTENCES.map(({ text, place }) => `${text[0].toUpperCase()}${text.slice(1)} (${place})`));
  // all the slides, from the keyboard only
  await shown.keyboard.press('o');
  const all = shown.locator('dialog.all[open]');
  assert.equal(await all.locator('a').count(), 6);
  await all.locator('a').nth(3).focus();
  await shown.keyboard.press('Enter');
  assert.equal(await all.count(), 0);
  assert.equal(await current().locator('h2').textContent(), 'She books a class');
  // the picture, larger
  await current().locator('figure.is-shown button').focus();
  await shown.keyboard.press('Enter');
  assert.equal(await shown.locator('dialog.larger[open] img').count(), 1);
  await shown.keyboard.press('Escape');
  assert.equal(await shown.locator('dialog[open]').count(), 0);
  // what is not shown is not read either
  assert.equal(await shown.getByRole('heading', { level: 2 }).count(), 1);
});

Given('two stories, played to their end', async () => { await story('Nina\'s first class'); await story('Léa & Paul, at home'); });
When('the presentation is made as a site', () => makeSite(album.folder, site));
Then('it has a page, its style and its script, and a folder of pictures for each story', () => {
  assert.deepEqual(readdirSync(site, { recursive: true }).map(String).filter((f) => extname(f)).sort(), [
    'index.html', 'pictures/01-nina-s-first-class/01.jpg', 'pictures/01-nina-s-first-class/02.jpg', 'pictures/01-nina-s-first-class/03.jpg',
    'pictures/02-lea-paul-at-home/01.jpg', 'pictures/02-lea-paul-at-home/02.jpg', 'pictures/02-lea-paul-at-home/03.jpg', 'script.js', 'style.css',
  ]);
});
Then('its page is small', () => assert.ok(statSync(join(site, 'index.html')).size < 20_000));

Given('a presentation of a story, as a site', async () => { await story('Nina comes'); await make(); await makeSite(album.folder, site); });
When('it is opened in a folder of a web server', async () => {
  const types: Record<string, string> = { '.html': 'text/html', '.css': 'text/css', '.js': 'text/javascript', '.jpg': 'image/jpeg' };
  server = createServer((req, res) => {
    const path = new URL(req.url!, 'http://here').pathname.replace(/^\/demo\//, '').replace(/^$/, 'index.html');
    if (!existsSync(join(site, path))) return void res.writeHead(404).end();
    res.writeHead(200, { 'Content-Type': types[extname(path)] }).end(readFileSync(join(site, path)));
  });
  await new Promise<void>((ready) => server!.listen(0, '127.0.0.1', ready));
  await open(undefined, `http://127.0.0.1:${(server.address() as AddressInfo).port}/demo/`);
});
Then('it shows the same slides as the single file', async () => {
  const told = () => slides().evaluateAll((all) => all.map((s) => [(s as HTMLElement).dataset.kind, s.textContent, s.querySelector('img')?.alt]));
  const here = await told(), address = shown.url();
  const colour = () => shown.locator('.bar').evaluate((bar) => getComputedStyle(bar).display);
  assert.equal(await colour(), 'flex');
  await shown.goto(pathToFileURL(file).href);
  assert.deepEqual(here, await told());
  asked = [];
  await shown.goto('about:blank');
  await shown.goto(address);
});
Then('a picture is fetched only when it is about to be shown', async () => {
  const fetched = () => asked.filter((url) => url.endsWith('.jpg')).map((url) => url.slice(-6, -4));
  await shown.waitForLoadState('networkidle');
  assert.deepEqual(fetched(), []);
  // the story's title page: the first picture is next
  await shown.keyboard.press('ArrowRight');
  await shown.waitForLoadState('networkidle');
  await assertSoon(() => assert.deepEqual(fetched(), ['01']));
  await shown.keyboard.press('ArrowRight');
  assert.equal(await pictureShown().evaluate((img: HTMLImageElement) => img.decode().then(() => img.naturalWidth)), 2560);
  await assertSoon(() => assert.deepEqual(fetched(), ['01', '02']));
});
async function assertSoon(what: () => void): Promise<void> {
  for (let i = 0; ; i++) {
    try { return what(); } catch (e) { if (i === 40) throw e; }
    await new Promise((later) => setTimeout(later, 50));
  }
}

Given('a presentation made the night before', () => {
  writeFileSync(file, 'the night before');
  mkdirSync(site);
  writeFileSync(join(site, 'index.html'), 'the night before');
});
Given('one of the stories did not reach its end', async () => { await story('Nina comes'); await story('Lena cancels', SENTENCES.slice(0, 1), false); });
Then('no presentation is made, neither as a file nor as a site, and the one before is not kept in its place', async () => {
  assert.equal(await makeSite(album.folder, site), false);
  assert.deepEqual([existsSync(file), existsSync(site)], [false, false]);
});

Given('a picture of the payment page', async () => {
  await story('Nina pays', [{ text: 'She pays', at: 'http://localhost:8095/c/pay/cs_1', person: nina, place: '' }]);
});
Then('it says that the payment is simulated', async () => {
  assert.equal(await shown.locator('section[data-kind=sentence] .place').textContent(), 'Simulated payment');
  assert.match(readFileSync(file, 'utf8'), /payment is simulated/i);
});
