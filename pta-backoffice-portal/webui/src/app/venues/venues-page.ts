import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';

import { problemDetail } from '../api';
import { t } from '../i18n/i18n';
import { Venue, VenuesService } from './venues.service';

/** The places where the business's sessions take place: add, change, remove. */
@Component({
  selector: 'pta-venues-page',
  imports: [ReactiveFormsModule],
  templateUrl: './venues-page.html',
})
export class VenuesPage {
  private readonly service = inject(VenuesService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly venues = this.service.venues;
  protected readonly t = t;
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  /** the venue in the form; 'new' for one to add, null: no form */
  protected readonly editing = signal<Venue | 'new' | null>(null);

  protected readonly form = this.fb.group({
    name: ['', Validators.required],
    address: [''],
    accessNotes: [''],
    mapUrl: [''],
  });

  constructor() {
    // one changed elsewhere meanwhile
    this.venues.reload();
  }

  protected edit(venue: Venue | 'new') {
    this.error.set('');
    this.saved.set('');
    const v = venue === 'new' ? null : venue;
    this.form.reset({ name: v?.name ?? '', address: v?.address ?? '', accessNotes: v?.accessNotes ?? '', mapUrl: v?.mapUrl ?? '' });
    this.editing.set(venue);
  }

  protected async save() {
    const editing = this.editing();
    if (!editing) return;
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.error.set(t('venues.required'));
      return;
    }
    await this.run(async () => {
      const venue = await this.service.save(editing === 'new' ? null : editing.id, this.form.getRawValue());
      this.saved.set(t('venues.saved', { name: venue.name }));
    });
  }

  protected async remove(venue: Venue) {
    if (!confirm(t('venues.confirmRemove', { name: venue.name }))) return;
    await this.run(() => this.service.remove(venue.id));
  }

  private async run(action: () => Promise<void>) {
    this.busy.set(true);
    this.error.set('');
    this.saved.set('');
    try {
      await action();
      this.editing.set(null);
      this.venues.reload();
    } catch (e) {
      this.error.set(problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
