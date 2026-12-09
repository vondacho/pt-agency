import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { lang, locale, t } from '../i18n/i18n';
import { problemDetail } from '../sessions/booking-actions.service';
import { ThemeService } from '../theme/theme.service';
import { Block, inLang, pictureUrl, Program, ProgramsService } from './programs.service';

/**
 * The participant's training programmes in this business, as their coach assigned them: each session with its
 * exercises, what to do (sets, reps or seconds, load, tempo, rest), the steps, pictures and video. Printable.
 */
@Component({
  selector: 'pta-program-page',
  imports: [RouterLink],
  templateUrl: './program-page.html',
  styleUrl: './program-page.scss',
})
export class ProgramPage {
  private readonly service = inject(ProgramsService);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly pictureUrl = pictureUrl;
  protected readonly themes = inject(ThemeService);
  protected readonly me = inject(AuthService).me;
  protected readonly loaded = inject(AuthService).loaded;

  /** undefined: loading */
  protected readonly programs = signal<Program[] | undefined>(undefined);
  protected readonly loadError = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected load() {
    this.loadError.set(null);
    this.service.mine().then(list => this.programs.set(list)).catch(e => {
      // not signed in or not a participant yet: the page says so
      if ((e as { status?: number }).status === 401 || (e as { status?: number }).status === 403) this.programs.set([]);
      else this.loadError.set(problemDetail(e));
    });
  }

  protected date(iso: string | null | undefined): string {
    return iso ? new Date(`${iso}T00:00:00`).toLocaleDateString(locale(), { day: 'numeric', month: 'long', year: 'numeric' }) : '';
  }

  /** "3 × 10", "3 × 30 s" */
  protected dose(b: Block): string {
    return b.reps != null ? t('myPrograms.reps', { sets: b.sets, reps: b.reps }) : t('myPrograms.seconds', { sets: b.sets, seconds: b.seconds ?? 0 });
  }

  /** Each step on its line. */
  protected steps(text: string): string[] {
    return text.split('\n').map(s => s.trim()).filter(s => !!s);
  }

  protected print() {
    window.print();
  }
}
