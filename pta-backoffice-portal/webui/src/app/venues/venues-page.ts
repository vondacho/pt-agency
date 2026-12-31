import { Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';

import { problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { COUNTRIES, countryName } from '../countries';
import { EquipmentService } from '../equipment/equipment.service';
import { t } from '../i18n/i18n';
import { MapService } from '@pta/webui-kit/map/map.service';
import { Pin, Position, VenueMap } from '@pta/webui-kit/map/venue-map';
import { Place, Venue, VenuesService } from './venues.service';

/** The position typed or given by the map: null for none, undefined when only half of one, or off the map. */
export function positionOf(latitude: number | null, longitude: number | null): Position | null | undefined {
  if (latitude == null && longitude == null) return null;
  if (latitude == null || longitude == null || Math.abs(latitude) > 90 || Math.abs(longitude) > 180) return undefined;
  return { latitude, longitude };
}

/** The places where the business's sessions take place: add, change, remove, and place on the map. */
@Component({
  selector: 'pta-venues-page',
  imports: [ReactiveFormsModule, RouterLink, VenueMap],
  templateUrl: './venues-page.html',
})
export class VenuesPage {
  private readonly service = inject(VenuesService);
  private readonly auth = inject(AuthService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly venues = this.service.venues;
  /** the equipment coaches found damaged or missing, for the staff to settle */
  private readonly waiting = inject(EquipmentService).attention();
  protected readonly attention = computed(() => (this.waiting.hasValue() ? this.waiting.value().reports + this.waiting.value().maintenance : 0));
  protected readonly t = t;
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly saved = signal('');
  /** the venue in the form; 'new' for one to add, null: no form */
  protected readonly editing = signal<Venue | 'new' | null>(null);

  protected readonly form = this.fb.group({
    name: ['', Validators.required],
    address: [''],
    country: ['', Validators.required],
    accessNotes: [''],
    mapUrl: [''],
    latitude: this.fb.control<number | null>(null),
    longitude: this.fb.control<number | null>(null),
  });
  private readonly typed = toSignal(this.form.valueChanges, { initialValue: this.form.value });

  protected readonly map = inject(MapService);
  protected readonly countryName = countryName;
  /** those the map covers first, and the venue's own */
  protected readonly countries = computed(() =>
    [...new Set([...this.map.settings.value().countries ?? [], ...COUNTRIES, this.typed().country ?? ''])].filter(Boolean));
  /** the venue in the form has a map, and its address can be looked up */
  protected readonly mapped = computed(() => this.map.covers(this.typed().country));
  protected readonly searched = computed(() => !!this.map.settings.value().searched?.includes(this.typed().country ?? ''));
  /** the places found for the address, to choose from; null: not looked up */
  protected readonly places = signal<Place[] | null>(null);
  protected readonly finding = signal(false);
  protected readonly pins = computed((): Pin[] => {
    const { name, latitude, longitude } = this.typed();
    const at = positionOf(latitude ?? null, longitude ?? null);
    return at ? [{ id: 'venue', name: name || t('venues.pin'), ...at }] : [];
  });
  /** another venue: the map opens around it */
  protected readonly near = computed(() => this.venues.value().find(v => v.position && this.map.covers(v.country))?.position ?? null);

  constructor() {
    // one changed elsewhere meanwhile
    this.venues.reload();
  }

  protected edit(venue: Venue | 'new') {
    this.error.set('');
    this.saved.set('');
    const v = venue === 'new' ? null : venue;
    this.form.reset({ name: v?.name ?? '', address: v?.address ?? '',
      // told by the currency until staff say it
      country: v?.country ?? (this.auth.currency() === 'CHF' ? 'CH' : ''), accessNotes: v?.accessNotes ?? '', mapUrl: v?.mapUrl ?? '',
      latitude: v?.position?.latitude ?? null, longitude: v?.position?.longitude ?? null });
    this.places.set(null);
    this.editing.set(venue);
  }

  /** The address on the map: at once when only one place is found, else staff choose. */
  protected async find() {
    const address = this.form.controls.address.value.trim();
    this.error.set('');
    this.places.set(null);
    if (!address) {
      this.error.set(t('venues.needAddress'));
      return;
    }
    const editing = this.editing();
    this.finding.set(true);
    try {
      const places = await this.service.find(address);
      // another venue was opened meanwhile
      if (this.editing() !== editing) return;
      if (places.length === 1) this.place(places[0]);
      else this.places.set(places);
    } catch (e) {
      if (this.editing() === editing) this.error.set(problemDetail(e));
    } finally {
      this.finding.set(false);
    }
  }

  protected place(at: Position | null) {
    this.form.patchValue({ latitude: at?.latitude ?? null, longitude: at?.longitude ?? null });
    this.places.set(null);
  }

  protected async save() {
    const editing = this.editing();
    if (!editing) return;
    const { latitude, longitude, ...venueInput } = this.form.getRawValue();
    const position = positionOf(latitude, longitude);
    if (position === undefined) {
      this.error.set(t('venues.badPosition'));
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.error.set(t(this.form.controls.name.invalid ? 'venues.required' : 'venues.needCountry'));
      return;
    }
    await this.run(async () => {
      const venue = await this.service.save(editing === 'new' ? null : editing.id, { ...venueInput, position });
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
