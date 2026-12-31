import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AuthService } from '../auth/auth.service';
import { Key, t, tp } from '../i18n/i18n';
import { titleOf, translated } from '../i18n/translated';
import { price } from '../me/my-space.model';
import { MyBookings, MyProfile } from '../me/my-space.service';
import { problemDetail, refusalCode } from '../sessions/booking-actions.service';
import { dayAndMonth, longDay } from '@pta/webui-kit/calendar';
import { addDays, startOfWeek, today } from '@pta/webui-kit/dates';
import { Session, shortTime } from '../sessions/session.model';
import { ThemeService } from '@pta/webui-kit/theme';
import { CatalogueService } from '../shop/catalogue.service';
import { AppointmentService, Format, Slot, SlotQuery } from './appointment.service';

/** pta-booking's refusals the page says in the participant's language. */
const KNOWN_REFUSALS = ['SlotNotFree', 'NoActiveSubscription', 'OutsideHomeArea', 'AddressNeeded', 'VenueNeeded',
  'TooManyPeople', 'FormatNotOffered'];

/**
 * Booking a training (personal training) in a free slot of the coach: the training, where (at home, remotely, in the
 * gym) and with how many people, a free slot of the week, then the booking with a session of the participant's pass.
 */
@Component({
  selector: 'pta-book-page',
  imports: [RouterLink],
  templateUrl: './book-page.html',
  styleUrl: './book-page.scss',
})
export class BookPage {
  protected readonly t = t;
  protected readonly titleOf = titleOf;
  protected readonly translated = translated;
  protected readonly tp = tp;
  protected readonly price = price;
  /** For the sign-in links: they tell the sign-in pages the mode and the language. */
  protected readonly themes = inject(ThemeService);
  private readonly auth = inject(AuthService);
  /** The chosen service's trial, offered to a newcomer. */
  protected readonly trial = computed(() => (this.auth.newcomer() ? this.service()?.trial ?? null : null));
  protected readonly me = this.auth.me;
  private readonly api = inject(AppointmentService);
  private readonly myBookings = inject(MyBookings);
  private readonly profile = inject(MyProfile).profile;

  protected readonly services = this.api.services;
  /** Whether a session can be paid online when booked (otherwise: with a pass only). */
  protected readonly online = inject(CatalogueService).online;
  /** `cancelled` when back from Stripe's page left without paying. */
  readonly payment = input<string>();
  /** The slot that was held for them meanwhile. */
  readonly held = input<string>();
  /** Whether that slot is free again; unknown until told. */
  protected readonly freed = signal<boolean | undefined>(undefined);
  protected readonly cancelledDismissed = signal(false);
  protected readonly paying = signal(false);
  protected readonly gyms = this.api.gyms;

  protected readonly serviceId = signal<string | null>(null);
  protected readonly format = signal<Format | null>(null);
  protected readonly people = signal(1);
  protected readonly street = signal('');
  protected readonly postcode = signal('');
  protected readonly town = signal('');
  protected readonly gym = signal('');
  private readonly firstWeek = startOfWeek(today());
  protected readonly weekStart = signal(this.firstWeek);
  protected readonly slot = signal<Slot | null>(null);

  protected readonly pending = signal(false);
  protected readonly error = signal<{ code?: string; text: string } | null>(null);
  protected readonly booked = signal<Session | null>(null);

  protected readonly service = computed(() =>
    (this.services.hasValue() ? this.services.value() : []).find(s => s.id === this.serviceId()));
  protected readonly formatPrice = computed(() => this.service()?.formats.find(f => f.format === this.format())?.price);
  protected readonly peopleChoices = computed(() => Array.from({ length: this.service()?.maxPeople ?? 1 }, (_, i) => i + 1));

  /** The free slots to ask for, once the training and the place are known. */
  private readonly query = computed<SlotQuery | undefined>(() => {
    const service = this.service();
    const format = this.format();
    if (!service || !format) return undefined;
    if (format === 'HOME' && !this.postcode().trim()) return undefined;
    if (format === 'GYM' && !this.gym()) return undefined;
    const from = this.weekStart() < today() ? today() : this.weekStart();
    return { service: service.id, format, from, to: addDays(this.weekStart(), 6), postcode: format === 'HOME' ? this.postcode().trim() : undefined };
  });
  protected readonly slots = this.api.slotsFor(this.query);
  protected readonly waitingForPlace = computed(() => !!this.service() && !!this.format() && !this.query());

  /** The week's free slots, per day. */
  protected readonly days = computed(() => {
    const byDay = new Map<string, Slot[]>();
    for (const s of this.slots.hasValue() ? this.slots.value() : []) {
      const day = s.start.slice(0, 10);
      byDay.set(day, [...(byDay.get(day) ?? []), s]);
    }
    return [...byDay.entries()].map(([day, slots]) => ({ day, label: longDay(day), slots }));
  });
  protected readonly canGoBack = computed(() => this.weekStart() > this.firstWeek);

  constructor() {
    effect(() => {
      if (this.payment() === 'cancelled') void this.release(this.held());
    });
    // a home session: the participant's address, unless they gave another one
    effect(() => {
      const delivery = this.profile.hasValue() ? this.profile.value()?.delivery : undefined;
      if (delivery && !this.street() && !this.postcode()) {
        this.street.set(delivery.streetNo ?? '');
        this.postcode.set(delivery.zip ?? '');
        this.town.set(delivery.city ?? '');
      }
    });
  }

  private async release(held: string | undefined) {
    const freed = !!held && await this.api.release(held).then(() => true, () => false);
    this.freed.set(freed);
    if (freed) this.slots.reload();
  }

  protected chooseService(id: string) {
    this.serviceId.set(id);
    const formats = this.service()?.formats ?? [];
    this.format.set(formats.length === 1 ? formats[0].format : null);
    this.people.set(1);
    this.reset();
  }

  protected chooseFormat(format: Format) {
    this.format.set(format);
    this.reset();
  }

  protected input(target: { set(value: string): void }, event: Event) {
    target.set((event.target as HTMLInputElement | HTMLSelectElement).value);
    this.slot.set(null);
  }

  protected choosePeople(event: Event) {
    this.people.set(Number((event.target as HTMLSelectElement).value));
  }

  protected week(delta: number) {
    this.weekStart.set(addDays(this.weekStart(), 7 * delta));
    this.slot.set(null);
  }

  /** The week's Monday, in words. */
  protected weekName(): string {
    return dayAndMonth(this.weekStart());
  }

  protected time(slot: Slot): string {
    return shortTime(slot.start.slice(11));
  }

  protected when(slot: Slot): string {
    return `${longDay(slot.start.slice(0, 10))}, ${this.time(slot)}`;
  }

  /** Where the session takes place, in the participant's words. */
  protected where(): string {
    switch (this.format()) {
      case 'HOME': return [this.street().trim(), [this.postcode().trim(), this.town().trim()].filter(Boolean).join(' ')].filter(Boolean).join(', ');
      case 'GYM': return (this.gyms.hasValue() ? this.gyms.value() : []).find(g => g.id === this.gym())?.name ?? '';
      default: return t('appointment.REMOTE');
    }
  }

  protected formatLabel(format: Format): string {
    return t(`appointment.${format}` as Key);
  }

  protected fromPrice(formats: { price: number }[]): number {
    return Math.min(...formats.map(f => f.price));
  }

  /** What is booked, as the services expect it. */
  private appointment() {
    const service = this.service();
    const format = this.format();
    const slot = this.slot();
    if (!service || !format || !slot) return undefined;
    return {
      service: service.id, format, start: slot.start, people: this.people(),
      address: format === 'HOME' ? [this.street().trim(), this.town().trim()].filter(Boolean).join(', ') : undefined,
      postcode: format === 'HOME' ? this.postcode().trim() : undefined,
      venue: format === 'GYM' ? this.gym() : undefined,
    };
  }

  /** Pays for the session alone: the slot is held, Stripe's page, then booked once paid. */
  protected async payAndBook() {
    const appointment = this.appointment();
    if (!appointment) return;
    this.paying.set(true);
    this.error.set(null);
    try {
      await this.api.payAndBook(appointment);
    } catch (e) {
      this.refused(e);
    } finally {
      this.paying.set(false);
    }
  }

  protected async book() {
    const appointment = this.appointment();
    if (!appointment) return;
    this.pending.set(true);
    this.error.set(null);
    try {
      const session = await this.api.book(appointment);
      this.booked.set(session);
      this.myBookings.bookings.reload();
    } catch (e) {
      this.refused(e);
    } finally {
      this.pending.set(false);
    }
  }

  /** A refusal, said in the participant's language; a slot taken meanwhile: the free slots again. */
  private refused(e: unknown) {
    const code = refusalCode(e);
    this.error.set(code && KNOWN_REFUSALS.includes(code)
      ? { code, text: t(`appointment.errors.${code}` as Key) }
      : { text: problemDetail(e) });
    if (code === 'SlotNotFree') {
      this.slot.set(null);
      this.slots.reload();
    }
  }

  protected again() {
    this.booked.set(null);
    this.reset();
  }

  private reset() {
    this.slot.set(null);
    this.error.set(null);
    this.weekStart.set(this.firstWeek);
  }
}
