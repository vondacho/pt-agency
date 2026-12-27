import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { Key, lang, t } from '../i18n/i18n';
import { translated } from '../i18n/translated';
import { shortDate } from '../me/my-space.model';
import { problemDetail } from '../sessions/booking-actions.service';
import { ThemeService } from '../theme/theme.service';
import { ExerciseDetails } from '../training/exercise-details';
import { inLang } from '../training/programs.service';
import { fileUrl, Library, LibraryContent, LibraryService, packPictureUrl } from './library.service';

/**
 * What the participant bought to open online, theirs for good: digital products (sounds and videos play here, other
 * files and videos hosted elsewhere open in a new tab) and packs of exercises.
 */
@Component({
  selector: 'pta-library-page',
  imports: [ExerciseDetails, RouterLink],
  templateUrl: './library-page.html',
  styleUrl: './library-page.scss',
})
export class LibraryPage {
  private readonly service = inject(LibraryService);
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;
  protected readonly translated = translated;
  protected readonly shortDate = shortDate;
  protected readonly fileUrl = fileUrl;
  protected readonly packPictureUrl = packPictureUrl;
  protected readonly themes = inject(ThemeService);
  protected readonly me = inject(AuthService).me;
  protected readonly loaded = inject(AuthService).loaded;

  /** undefined: loading */
  protected readonly library = signal<Library | undefined>(undefined);
  protected readonly loadError = signal<string | null>(null);

  constructor() {
    this.load();
  }

  protected load() {
    this.loadError.set(null);
    this.service.mine().then(mine => this.library.set(mine)).catch(e => {
      // not signed in or not a participant yet: the page says so
      if ((e as { status?: number }).status === 401 || (e as { status?: number }).status === 403) this.library.set({ products: [], packs: [] });
      else this.loadError.set(problemDetail(e));
    });
  }

  protected kind(c: LibraryContent): 'link' | 'audio' | 'video' | 'image' | 'pdf' {
    if (c.url) return 'link';
    const [type] = (c.contentType ?? '').split('/');
    return type === 'audio' || type === 'video' || type === 'image' ? type : 'pdf';
  }

  protected kindLabel(c: LibraryContent): string {
    return t(`library.kind.${this.kind(c)}` as Key);
  }
}
