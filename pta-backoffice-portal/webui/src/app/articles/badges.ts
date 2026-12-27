import { Key, t } from '../i18n/i18n';

/**
 * An article's badges (pta-shopping's profile tags) as the form asks for them: what the article is, how long it is
 * valid, whether it is a trial, and its themes. Reading an article's tags and writing them back loses none.
 */
export const TYPES = ['GROUP', 'PERSONAL', 'OTHER_SESSION', 'SUBSCRIPTION', 'PASS', 'PROGRAM', 'EXERCISES', 'DIGITAL', 'PRODUCT'] as const;
export type ArticleType = (typeof TYPES)[number];

/** The tags that say an article is of that type. */
const TYPE_TAGS: Record<ArticleType, readonly string[]> = {
  GROUP: ['SESSION', 'COURSE'],
  PERSONAL: ['SESSION', 'PERSONAL_TRAINING'],
  OTHER_SESSION: ['SESSION'],
  SUBSCRIPTION: ['SUBSCRIPTION'],
  PASS: ['PASS'],
  PROGRAM: ['PROGRAM'],
  EXERCISES: ['EXERCISES'],
  DIGITAL: ['DIGITAL'],
  PRODUCT: ['PRODUCT'],
};
/** The first type whose tags the article has is its own (the shop's order: a subscription, a programme, a pass, a pack of exercises, then a digital product); otherwise it is a product,
 * tagged so since products are sold online: saving an older one tags it. */
const RECOGNISED: readonly ArticleType[] = ['SUBSCRIPTION', 'PROGRAM', 'PASS', 'EXERCISES', 'DIGITAL', 'GROUP', 'PERSONAL', 'OTHER_SESSION'];

export const DURATIONS = ['ONE_SESSION', 'ONE_DAY', 'ONE_WEEK', 'ONE_MONTH', 'TWO_MONTHS', 'THREE_MONTHS', 'ONE_YEAR'] as const;
const TRIAL = 'TRIAL';

const ACTIVITY_THEMES = ['WELLNESS', 'SAUNA', 'HAMMAM', 'SWIMMING', 'MASSAGE'];
const PRODUCT_THEMES = ['DRINK', 'SNACK', 'MASS_GAINER'];
const KNOWN_THEMES = [...ACTIVITY_THEMES, ...PRODUCT_THEMES];

/** The tags with a meaning of their own: not themes. */
const RESERVED = new Set<string>([...Object.values(TYPE_TAGS).flat(), ...DURATIONS, TRIAL]);
/** Tags that say nothing: no longer offered, only shown where an article has them. */
const RETIRED = new Set(['FREE', 'CHARGEABLE']);

export interface Badges {
  type: ArticleType;
  /** only of a subscription or a pass; '': none chosen, a year */
  duration: string;
  trial: boolean;
  themes: string[];
}

interface Tagged {
  profile?: string[] | null;
  grants?: string[] | null;
}

/** Whether the article opens others: a subscription or a pass. */
export function isAccess(type: ArticleType | null): boolean {
  return type === 'SUBSCRIPTION' || type === 'PASS';
}

/** Whether the article takes place at a time: it is planned, or booked as an appointment. */
export function isSession(type: ArticleType | null): boolean {
  return type === 'GROUP' || type === 'PERSONAL' || type === 'OTHER_SESSION';
}

/** Whether customers use it by sessions, which a quota may count: not what they collect or open online. */
export function countsSessions(type: ArticleType | null): boolean {
  return type !== 'PRODUCT' && type !== 'DIGITAL' && type !== 'EXERCISES';
}

export function read(profile: readonly string[] | null | undefined): Badges {
  const tags = [...new Set(profile ?? [])];
  const type = RECOGNISED.find(candidate => TYPE_TAGS[candidate].every(tag => tags.includes(tag))) ?? 'PRODUCT';
  const access = isAccess(type);
  const duration = access ? DURATIONS.find(d => tags.includes(d)) ?? '' : '';
  const trial = access && tags.includes(TRIAL);
  // what is left stays visible, and saved, as a theme
  const themes = tags.filter(tag => !TYPE_TAGS[type].includes(tag) && tag !== duration && !(trial && tag === TRIAL));
  return { type, duration, trial, themes };
}

export function write(badges: Badges): string[] {
  const access = isAccess(badges.type);
  return [...new Set([
    ...TYPE_TAGS[badges.type],
    ...(access && badges.duration ? [badges.duration] : []),
    ...(access && badges.trial ? [TRIAL] : []),
    ...badges.themes,
  ])];
}

/** The themes to choose from: the usual ones of the type, those the business already uses, those chosen. */
export function themesFor(type: ArticleType | null, articles: readonly Tagged[], chosen: readonly string[]): string[] {
  const used = articles.flatMap(a => [...(a.profile ?? []), ...(a.grants ?? [])])
    .filter(tag => !RESERVED.has(tag) && !RETIRED.has(tag) && !KNOWN_THEMES.includes(tag)).sort();
  return [...new Set([...(type === 'PRODUCT' ? PRODUCT_THEMES : ACTIVITY_THEMES), ...used, ...chosen])];
}

/** A theme as typed → its tag: "Ski kids" → SKI_KIDS; null when nothing is left, or when the tag means something else. */
export function themeTag(typed: string): string | null {
  const tag = typed.trim().toUpperCase().replace(/[^\p{L}\p{N}]+/gu, '_').replace(/^_+|_+$/g, '');
  return tag && !RESERVED.has(tag) && !RETIRED.has(tag) ? tag : null;
}

/**
 * Ticks or unticks what a subscription or pass opens. The shop opens a session only when every one of its tags is
 * granted, SESSION included: it goes with the first choice and leaves with the last.
 */
export function toggleGrant(grants: readonly string[], tag: string): string[] {
  if (!grants.includes(tag)) return [...new Set([...grants, 'SESSION', tag])];
  const left = grants.filter(g => g !== tag);
  return left.some(g => g !== 'SESSION') ? left : [];
}

/** pta-shopping's rule: a subscription or pass opens a session when its grants cover all the session's tags. */
export function opens(access: Tagged, session: Tagged): boolean {
  return (session.profile ?? []).every(tag => (access.grants ?? []).includes(tag));
}

/** A tag in words: the portal's own for those it knows, else the business's, made readable (SKI_KIDS → Ski kids). */
export function tagLabel(tag: string): string {
  if (KNOWN_THEMES.includes(tag) || RESERVED.has(tag) || RETIRED.has(tag)) return t(`badges.tag.${tag}` as Key);
  const words = tag.replaceAll('_', ' ').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

export function typeLabel(type: ArticleType): string {
  return t(`badges.type.${type}` as Key);
}

export function typeHint(type: ArticleType): string {
  return t(`badges.hint.${type}` as Key);
}

/** An article's badges in words, its type first. */
export function labels(profile: readonly string[] | null | undefined): string[] {
  const badges = read(profile);
  return [typeLabel(badges.type), ...write(badges).filter(tag => !TYPE_TAGS[badges.type].includes(tag)).map(tagLabel)];
}
