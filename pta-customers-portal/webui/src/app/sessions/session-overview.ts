import { afterNextRender, Component, computed, DestroyRef, ElementRef, inject, input, output, signal, viewChild } from '@angular/core';
import { RouterLink } from '@angular/router';

import { hasStarted } from '@pta/webui-kit/schedule';
import { SessionActions } from './session-actions';
import { availabilityLabel, availabilityOf, Me, shortTime } from './session.model';
import { cancellationLabel, seatsRules, SessionOverviewService } from './session-overview.model';
import { briefDay } from '@pta/webui-kit/calendar';
import { Key, lang, t } from '../i18n/i18n';
import { titleOf, translated } from '../i18n/translated';
import { MapToggle } from '@pta/webui-kit/map/map-toggle';
import type { Pin } from '@pta/webui-kit/map/venue-map';
import { price } from '../me/my-space.model';

export type OverviewTab = 'about' | 'place' | 'join';

/**
 * A session's overview in a modal dialog: the key facts at the top, then tabs for what the course works on, where and
 * with whom, and how to join; the booking actions stay at hand below. Esc, the close button or a click outside closes it; focus then returns to
 * the element that opened it.
 */
@Component({
  selector: 'pta-session-overview',
  imports: [MapToggle, RouterLink, SessionActions],
  templateUrl: './session-overview.html',
  styleUrl: './session-overview.scss',
})
export class SessionOverviewDialog {
  protected readonly t = t;
  protected readonly titleOf = titleOf;
  protected readonly translated = translated;
  readonly sessionId = input.required<string>();
  readonly me = input.required<Me>();
  readonly today = input.required<string>();
  readonly now = input.required<number>();
  /** The dialog asks to be closed. */
  readonly closed = output<void>();
  /** The participant wants the session's day. */
  readonly showDay = output<{ day: string; session: string }>();
  /** A booking or a cancellation succeeded: the planning should be reloaded. */
  readonly changed = output<void>();

  protected readonly overview = inject(SessionOverviewService).overviewOf(this.sessionId);
  protected readonly tabs: { id: OverviewTab; label: Key }[] = [
    { id: 'about', label: 'overview.about' },
    { id: 'place', label: 'overview.place' },
    { id: 'join', label: 'overview.join' },
  ];
  protected readonly tab = signal<OverviewTab>('about');
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  private readonly opener = typeof document !== 'undefined' ? (document.activeElement as HTMLElement | null) : null;

  protected readonly value = computed(() => (this.overview.hasValue() ? this.overview.value() : undefined));
  protected readonly session = computed(() => this.value()?.session);
  protected readonly when = computed(() => {
    const s = this.session();
    return s ? `${briefDay(s.day)} · ${shortTime(s.start)}–${shortTime(s.stop)}` : '';
  });
  protected readonly availability = computed(() => {
    const s = this.session();
    return s ? { kind: availabilityOf(s).kind, label: availabilityLabel(availabilityOf(s)) } : null;
  });
  protected readonly started = computed(() => {
    const s = this.session();
    return !!s && hasStarted(s, this.today(), this.now());
  });
  protected readonly seats = computed(() => {
    const s = this.session();
    return s ? seatsRules(s) : [];
  });
  protected readonly cancellation = computed(() => {
    const v = this.value();
    return v ? cancellationLabel(v) : '';
  });
  /** The course in the current language: each text translated, else as written. */
  protected readonly course = computed(() => {
    const course = this.value()?.course;
    return course && { ...course, ...course.translations?.[lang()] };
  });
  /** The venue on the map, when it is placed. */
  protected readonly pins = computed((): Pin[] => {
    const venue = this.value()?.venue;
    return venue?.position ? [{ id: venue.id, name: venue.name, ...venue.position }] : [];
  });
  /** What gives access, the trial only for a newcomer. */
  private readonly access = computed(() => (this.value()?.access ?? []).filter(a => !a.trial || a.held || this.me().newcomer !== false));
  protected readonly onSale = computed(() => this.access().some(a => a.onSale));
  /** The participant holds a free pass for this session: it pays before anything else. */
  protected readonly free = computed(() => this.access().find(a => a.offered && !a.reserved));
  protected readonly reserved = computed(() => this.access().some(a => a.reserved));
  protected readonly heldNames = computed(() => this.access().filter(a => a.held).map(a => translated(a.name, a.names)).join(', '));
  protected readonly accessNames = computed(() => this.access().filter(a => !a.offered).map(a => translated(a.name, a.names)).join(', '));
  /** A trial on sale for this session, offered to a newcomer: "try it for CHF 10". */
  protected readonly trial = computed(() => this.access().find(a => a.trial && a.onSale && !a.held) ?? null);
  protected readonly price = price;

  constructor() {
    afterNextRender(() => {
      const dialog = this.dialog().nativeElement;
      if (dialog.open) return;
      // jsdom has no showModal
      if (typeof dialog.showModal === 'function') dialog.showModal();
      else dialog.setAttribute('open', '');
    });
    inject(DestroyRef).onDestroy(() => {
      if (this.opener?.isConnected) this.opener.focus();
    });
  }

  /** Tabs pattern: arrows move between tabs (wrapping), Home and End go to the first and last one. */
  protected onTabKey(event: KeyboardEvent) {
    const ids = this.tabs.map(t => t.id);
    const current = ids.indexOf(this.tab());
    const target = {
      ArrowRight: (current + 1) % ids.length,
      ArrowLeft: (current - 1 + ids.length) % ids.length,
      Home: 0,
      End: ids.length - 1,
    }[event.key];
    if (target === undefined) return;
    event.preventDefault();
    this.tab.set(ids[target]);
    const host = this.dialog().nativeElement;
    queueMicrotask(() => host.querySelector<HTMLElement>(`#ov-tab-${ids[target]}`)?.focus());
  }

  /** Esc: let the page remove the dialog (and the URL parameter) rather than the browser closing it. */
  protected onCancel(event: Event) {
    event.preventDefault();
    this.closed.emit();
  }

  /** A click on the backdrop (the dialog itself, outside its content) closes it. */
  protected onClick(event: MouseEvent) {
    if (event.target === this.dialog().nativeElement) this.closed.emit();
  }

  protected onChanged() {
    this.overview.reload();
    this.changed.emit();
  }
}
