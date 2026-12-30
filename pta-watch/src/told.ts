/** Something a check found wrong. */
export interface Finding {
  /** what is wrong, as the operator reads it; the same words as long as it is the same thing */
  what: string;
  /** what to do, in one sentence */
  todo: string;
  /** how long it may be so before the operator is told (ms) */
  after: number;
  /** since when, if the check knows; else since it was first seen */
  since?: Date;
  /** it is at least that old, whatever was seen: the watcher may have started since */
  atLeastSince?: Date;
}

/** What one check says: what it found, or that it could not look. */
export interface Looked {
  check: string;
  findings: Finding[];
  /** what did not answer, e.g. NATS */
  silent?: string;
}

export interface Case extends Finding {
  check: string;
  since: Date;
  toldAt?: Date;
  over?: Date;
}

export interface News { begun: Case[]; lasting: Case[]; over: Case[] }

const MINUTE = 60_000;
const DAY = 24 * 60 * MINUTE;

/** What the operator knows: told once a thing lasts, again each day it still does, and when it is over. In memory. */
export class Told {
  private cases = new Map<string, Case>();
  /** what the operator was told of, since the last weekly e-mail */
  history: Case[] = [];

  look(now: Date, looked: Looked[]): News {
    const news: News = { begun: [], lasting: [], over: [] };
    for (const { check, findings, silent } of looked) {
      const found = silent ? [cannotLook(silent)] : findings;
      for (const finding of found) this.found(now, `${check}: ${finding.what}`, { ...finding, check }, news);
      const still = new Set(found.map((f) => `${check}: ${f.what}`));
      for (const [key, known] of this.cases) {
        // what could not be looked at is neither over nor worse
        if (known.check !== check || still.has(key) || silent) continue;
        this.end(now, key, known, news);
      }
    }
    return news;
  }

  /** What was told and is not over. */
  open(): Case[] {
    return [...this.cases.values()].filter((c) => c.toldAt);
  }

  private found(now: Date, key: string, finding: Finding & { check: string }, news: News): void {
    const known = this.cases.get(key);
    const seen = [known?.since ?? now, finding.atLeastSince ?? now].reduce((a, b) => (a < b ? a : b));
    const since = finding.since ?? seen;
    const lasted = now.getTime() - since.getTime();
    if (lasted < finding.after) {
      // seen, but not for long enough; or, when the check knows since when, no longer
      if (known?.toldAt) this.end(now, key, known, news);
      else this.cases.set(key, { ...finding, since });
      return;
    }
    const current: Case = Object.assign(known ?? { ...finding, since }, { since: known?.toldAt ? known.since : since });
    this.cases.set(key, current);
    if (!current.toldAt) {
      news.begun.push(current);
      this.history.push(current);
    } else if (now.getTime() - current.toldAt.getTime() >= DAY) news.lasting.push(current);
    else return;
    current.toldAt = now;
  }

  private end(now: Date, key: string, known: Case, news: News): void {
    this.cases.delete(key);
    if (!known.toldAt) return;
    known.over = now;
    news.over.push(known);
  }
}

function cannotLook(silent: string): Finding {
  return { what: `${silent} does not answer the watcher`, after: 5 * MINUTE, todo: 'look at the pods and at the sites; while it lasts, what depends on it is not watched.' };
}
