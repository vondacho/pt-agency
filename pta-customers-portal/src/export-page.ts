import type { MyData } from './export.ts';
import { type Language, LOCALES, TEXTS } from './export-texts.ts';
import { healthWords } from '../webui/src/app/i18n/health-words.ts';

/** Written by this page; anything else is escaped. */
class Html {
  constructor(readonly value: string) {}
}
type Content = Html | string | number | null | undefined | false | Content[];

const ESCAPES: Record<string, string> = { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' };
function written(c: Content): string {
  if (c instanceof Html) return c.value;
  if (Array.isArray(c)) return c.map(written).join('');
  return c == null || c === false ? '' : String(c).replace(/[&<>"']/g, (x) => ESCAPES[x]);
}
/** Every value is escaped, unless written by {@code html} itself. */
const html = (parts: TemplateStringsArray, ...values: Content[]) => new Html(parts.map((p, i) => p + (i < values.length ? written(values[i]) : '')).join(''));

const STYLE = new Html(`
  :root { color-scheme: light dark; }
  body { max-width: 60rem; margin: 0 auto; padding: 1.5rem 1rem 4rem; font: 1rem/1.5 system-ui, sans-serif; }
  h1 { margin: 0 0 .5rem; } h2 { margin: 2.5rem 0 .75rem; font-size: 1.25rem; } h3 { margin: 1.5rem 0 .5rem; font-size: 1.05rem; }
  .none, .small { opacity: .75; } .small { font-size: .9rem; }
  dl { display: grid; grid-template-columns: minmax(8rem, 14rem) 1fr; gap: .35rem 1rem; margin: 0; } dt { opacity: .75; } dd { margin: 0; }
  dl.questions { grid-template-columns: 1fr auto; margin-top: 1rem; } dt, dd, td, p { overflow-wrap: anywhere; } dd, td, p { white-space: pre-line; }
  .wide { overflow-x: auto; } table { width: 100%; border-collapse: collapse; } th, td { padding: .4rem .75rem .4rem 0; text-align: left; vertical-align: top; border-bottom: 1px solid #8884; }
  @media (max-width: 40rem) {
    dl { grid-template-columns: 1fr; gap: 0; } dd { margin-bottom: .5rem; }
    /* each line of a table on its own, its columns named beside */
    thead { display: none; } table, tbody, tr, td { display: block; } tr { padding: .6rem 0; border-bottom: 1px solid #8884; }
    td { display: grid; grid-template-columns: 8rem 1fr; gap: .75rem; padding: .1rem 0; border: 0; } td::before { content: attr(data-label); opacity: .75; } td:empty { display: none; }
  }
`);

/** The page a client reads their data on, in one file, without the Internet: no script, no picture, no link. */
export function exportPage(data: MyData, business: string, language: Language, at: Date): string {
  const t = TEXTS[language];
  const words = healthWords[language] as unknown as Record<string, Record<string, string>>;
  const locale = LOCALES[language];
  const said = (sentence: string) => sentence.replaceAll('{business}', () => business);
  /** A day (yyyy-mm-dd) is that day everywhere; a moment is shown as its day here. */
  const date = (value: unknown) => {
    if (typeof value !== 'string' || !value) return undefined;
    const day = /^(\d{4})-(\d\d)-(\d\d)$/.exec(value);
    return new Intl.DateTimeFormat(locale, { dateStyle: 'long' }).format(day ? new Date(+day[1], +day[2] - 1, +day[3]) : new Date(value));
  };
  const word = (list: Record<string, string>, value: unknown) => (value == null ? undefined : list[String(value)] ?? String(value));
  const several = (list: Record<string, string>, values: unknown) => (Array.isArray(values) ? values.map((v) => word(list, v)).join(', ') : undefined);
  const nameIn = (names: Record<string, string> | undefined, otherwise?: string) => names?.[language] ?? otherwise ?? names?.en ?? Object.values(names ?? {})[0];
  const articleOf = (x: { article?: string; articleNames?: object }) => nameIn(x.articleNames as Record<string, string> | undefined, x.article);
  const address = (a: MyData['profile']['delivery']) => a && [a.streetNo, [a.zip, a.city].filter(Boolean).join(' '), a.region, a.country].filter(Boolean).join(', ');

  const facts = (rows: [string, Content][], kind = '') => html`<dl class="${kind}">${rows.filter(([, v]) => v != null && v !== '' && v !== false)
    .map(([label, v]) => html`<dt>${label}</dt><dd>${v}</dd>`)}</dl>`;
  /** Without the columns nobody has anything in. */
  const table = <T>(all: T[], columns: [string, (one: T) => Content][]) => {
    if (!all.length) return html`<p class="none">${t.none}</p>`;
    const used = columns.filter(([, of]) => all.some((one) => { const v = of(one); return v != null && v !== '' && v !== false; }));
    return html`<div class="wide"><table><thead><tr>${used.map(([label]) => html`<th scope="col">${label}</th>`)}</tr></thead><tbody>
      ${all.map((one) => html`<tr>${used.map(([label, of]) => html`<td data-label="${label}">${of(one)}</td>`)}</tr>`)}</tbody></table></div>`;
  };
  const section = (title: string, ...content: Content[]) => html`<section><h2>${title}</h2>${content}</section>`;

  const { profile: p, notes } = data;
  const money = (amount: number, currency: string) => new Intl.NumberFormat(locale, { style: 'currency', currency }).format(amount);
  const languageName = (code: unknown) => (typeof code === 'string' && code ? new Intl.DisplayNames([locale], { type: 'language' }).of(code) : undefined);

  const page = html`<!DOCTYPE html>
<html lang="${language}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<meta http-equiv="Content-Security-Policy" content="default-src 'none'; style-src 'unsafe-inline'">
<title>${t.title} – ${business}</title>
<style>${STYLE}</style>
</head>
<body>
<header><h1>${t.title}</h1><p>${said(t.intro).replace('{date}', date(at.toISOString())!)}</p><p class="small">${said(t.scope)}</p></header>
<main>
${(notes.business || notes.coaches) && section(t.notes, notes.business && html`<p>${said(t.notesBusiness)}</p>`, notes.coaches && html`<p>${t.notesCoaches}</p>`,
    html`<p>${said(t.notesAsk)}</p>`)}
${section(t.who, facts([
    [t.name, [p.firstName, p.lastName].filter(Boolean).join(' ')], [t.salutation, p.salutation], [t.birth, date(p.birth)], [t.gender, word(t.genders, p.gender)],
    [t.email, p.email], [t.phone, p.phone], [t.address, address(p.delivery)], [t.billing, address(p.billing)], [t.language, languageName(p.language)],
    [t.closed, data.closed && (date(data.closed.at) ?? t.yes)],
  ]))}
${section(t.subscriptions, table(data.subscriptions, [
    [t.what, articleOf], [t.from, (s) => date(s.from)], [t.to, (s) => date(s.to)], [t.sessionsLeft, (s) => s.sessionsLeft],
    [t.origin, (s) => (s.reward ? t.asReward : s.offered && t.offered)],
  ]))}
${section(t.requests, table(data.requests, [[t.what, articleOf], [t.on, (r) => date(r.requestedAt)], [t.state, (r) => word(t.requestStates, r.status)]]))}
${section(t.sessions, table(data.sessions, [
    [t.what, (s) => s.title], [t.on, (s) => `${date(s.day)}, ${String(s.start).slice(0, 5)}–${String(s.stop).slice(0, 5)}`], [t.place, (s) => s.location],
    [t.state, (s) => word(t.bookings, s.booking)], [t.presence, (s) => word(t.attendances, s.attendance)], [t.bookedOn, (s) => date(s.bookedAt)],
  ]))}
${section(t.payments, table(data.payments, [
    [t.what, (o) => (o.gift ? `${o.article} (${t.gift})` : o.article)], [t.amount, (o) => money(o.amount, o.currency)], [t.state, (o) => word(t.paymentStates, o.status)],
    [t.paidOn, (o) => date(o.paidAt) ?? date(o.createdAt)], [t.refundedOn, (o) => date(o.refundedAt)], [t.collectedOn, (o) => date(o.handedOverAt)],
  ]))}
${section(t.gifts, table(data.gifts, [
    [t.what, (g) => g.article], [t.sentTo, (g) => g.address], [t.message, (g) => g.message], [t.on, (g) => date(g.createdAt)], [t.state, (g) => word(t.states, g.state)],
  ]))}
${section(t.invitations, table(data.invitations, [[t.sentTo, (i) => i.address], [t.on, (i) => date(i.sentAt)], [t.state, (i) => word(t.states, i.state)]]))}
${section(t.rewards, table(data.rewards, [
    [t.what, (r) => articleOf(r) ?? t.freeSession], [t.amountOf, (r) => `${r.amount} ${r.kind === 'MONTHS' ? t.months : t.sessionsUnit}`],
    [t.for, (r) => word(t.sources, r.source)], [t.on, (r) => date(r.earnedAt)], [t.state, (r) => word(t.rewardStates, r.state)], [t.from, (r) => date(r.from)], [t.to, (r) => date(r.to)],
  ]))}
${section(t.health, data.health.length ? data.health.map((v) => html`<h3>${t.version} ${v.version}, ${date(v.submittedAt)}</h3>${facts([
    [t.goals, several(words.goals, v.goals)], [t.level, word(words.levels, v.level)], [t.weekly, v.sessionsPerWeek], [t.minutes, v.minutesPerSession],
    [t.equipment, several(words.equipment, v.equipment)], [t.conditions, several(words.conditions, v.conditions)], [t.injuries, v.injuries], [t.medications, v.medications],
    [t.remarks, v.notes], [t.consented, date(v.consentedAt)], [t.reviewed, date(v.reviewedAt)],
  ])}${facts(Object.keys(words.questions).filter((q) => v.screening?.[q] != null).map((q) => [words.questions[q], v.screening[q] ? t.yes : t.no]), 'questions')}`)
    : html`<p class="none">${t.noHealth}</p>`)}
${section(t.programmes, data.programmes.length ? data.programmes.map((g) => html`<h3>${g.title}</h3>${facts([
    [t.from, date(g.start)], [t.weeks, g.weeks], [t.remarks, g.notes], [t.state, g.status === 'ARCHIVED' && t.past],
  ])}${g.sessions.map((s: MyData['programmes'][number]['sessions'][number]) => html`<h4>${s.name}</h4>${s.notes && html`<p>${s.notes}</p>`}${table<any>(s.exercises, [
    [t.exercise, (b) => nameIn(b.names) ?? '–'], [t.sets, (b) => `${b.sets} × ${b.reps ?? `${b.seconds} s`}`], [t.load, (b) => b.load], [t.tempo, (b) => b.tempo],
    [t.rest, (b) => b.restSeconds != null && `${b.restSeconds} s`], [t.remarks, (b) => b.notes],
  ])}`)}`) : html`<p class="none">${t.none}</p>`)}
</main>
</body>
</html>
`;
  return page.value;
}
