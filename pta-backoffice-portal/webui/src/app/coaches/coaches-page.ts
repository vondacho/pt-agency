import { HttpClient, httpResource } from '@angular/common/http';
import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { t } from '../i18n/i18n';
import { Instructor, SessionsService } from '../sessions/sessions.service';

interface Ratings {
  instructor: string;
  /** article id → 1 to 5; a class left out is not rated */
  scores: Record<string, number>;
}

/** The business's coaches, and how well staff find each leads each class: what the proposals weigh. */
@Component({
  selector: 'pta-coaches-page',
  imports: [RouterLink],
  templateUrl: './coaches-page.html',
})
export class CoachesPage {
  private readonly http = inject(HttpClient);
  private readonly service = inject(SessionsService);

  protected readonly auth = inject(AuthService);

  protected readonly instructors = this.service.instructors;
  protected readonly classes = this.service.articles;
  protected readonly ratings = httpResource<Ratings[]>(() => '/api/ratings', { defaultValue: [] });
  protected readonly loading = computed(() => [this.instructors, this.classes, this.ratings].some(r => r.isLoading()));
  /** without what is saved, a save would erase it */
  protected readonly unavailable = computed(() => [this.instructors, this.classes, this.ratings].some(r => r.error()));
  protected readonly scores = [1, 2, 3, 4, 5];
  protected readonly t = t;
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');

  /** instructor → what was changed and not saved yet; 0: no longer rated */
  private readonly changes = signal<Record<string, Record<string, number>>>({});

  protected score(instructor: string, article: string): number {
    return this.changes()[instructor]?.[article] ?? this.stored(instructor)[article] ?? 0;
  }

  protected changed(instructor: string): boolean {
    return !!this.changes()[instructor];
  }

  protected rate(instructor: string, article: string, score: number) {
    this.saved.set('');
    this.changes.update(all => ({ ...all, [instructor]: { ...all[instructor], [article]: score } }));
  }

  protected async save(instructor: Instructor) {
    // the classes not shown here (removed since) keep theirs
    const all = { ...this.stored(instructor.id), ...this.changes()[instructor.id] };
    const scores = Object.fromEntries(Object.entries(all).filter(([, score]) => score > 0));
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    try {
      const ratings = await firstValueFrom(this.http.put<Ratings>(`/api/instructors/${instructor.id}/ratings`, { scores }));
      this.ratings.update(list => [...list.filter(r => r.instructor !== instructor.id), ratings]);
      this.changes.update(({ [instructor.id]: _, ...others }) => others);
      this.saved.set(t('coaches.saved', { name: instructor.name }));
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }

  private stored(instructor: string): Record<string, number> {
    return this.ratings.value().find(r => r.instructor === instructor)?.scores ?? {};
  }
}
