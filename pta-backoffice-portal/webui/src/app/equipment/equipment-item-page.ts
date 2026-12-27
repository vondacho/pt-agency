import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, input, resource, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { day as dayOf, money, problemDetail } from '../api';
import { AuthService } from '../auth/auth.service';
import { type Key, t, tp } from '../i18n/i18n';
import { addDays, today } from '../sessions/calendar';
import { VenuesService } from '../venues/venues.service';
import { amount, Change, countOf, Entry, EquipmentService, Health, HEALTHS, Kind, KINDS, Piece, Reason, REASONS, STATES, Stock, WHY } from './equipment.service';
import { Maintenance } from './maintenance';
import { PiecePicker } from './piece-picker';
import { Prices } from './prices';

const ACTIONS: Record<Kind, Key> = {
  ADDED: 'equipment.do.ADDED', COUNTED: 'equipment.do.COUNTED', HEALTH: 'equipment.do.HEALTH', MOVED: 'equipment.do.MOVED',
  REMOVED: 'equipment.do.REMOVED', USED: 'equipment.do.USED', MAINTAINED: 'equipment.do.MAINTAINED',
};

/** A kind of equipment: its counts by place and health, what happens to it, and its history. */
@Component({
  selector: 'pta-equipment-item-page',
  imports: [Maintenance, PiecePicker, Prices, RouterLink],
  templateUrl: './equipment-item-page.html',
  styles: '[data-change] { margin-top: 1.5rem; } .is-shown td { background: var(--surface-hover, rgb(37 99 235 / 8%)); font-weight: 600; } .check { display: flex; align-items: flex-start; gap: 0.5rem; }',
})
export class EquipmentItemPage {
  readonly id = input.required<string>();
  /** the number of the piece whose label was read (query) */
  readonly piece = input<string>();

  private readonly service = inject(EquipmentService);
  private readonly router = inject(Router);
  protected readonly venues = inject(VenuesService).venues;

  protected readonly t = t;
  protected readonly tp = tp;
  protected readonly dayOf = dayOf;
  protected readonly countOf = countOf;
  protected readonly healths = HEALTHS;
  protected readonly reasons = REASONS;
  protected readonly states = STATES;
  protected readonly why = WHY;
  protected readonly actions = ACTIONS;
  protected readonly today = today();

  private readonly auth = inject(AuthService);
  protected readonly owner = this.auth.owner;
  protected readonly currency = this.auth.currency;
  protected readonly number = computed(() => (/^[1-9]\d{0,5}$/.test(this.piece() ?? '') ? Number(this.piece()) : undefined));
  protected readonly item = resource({
    params: () => ({ id: this.id(), piece: this.number() }), loader: ({ params }) => this.service.one(params.id, params.piece),
  });
  protected readonly labelled = computed(() => this.item.hasValue() && !!this.item.value().labelled);
  /** a piece with a number is not counted: it is there, or taken off */
  protected readonly kinds = computed(() => KINDS.filter(k => k !== 'COUNTED' || !this.labelled()));
  /** which ones are asked by number */
  protected readonly picking = computed(() => this.labelled() && !['ADDED', 'USED'].includes(this.kind()));
  protected readonly gone = computed(() => !!this.number() && this.labelled() && !this.pieces().some(p => p.number === this.number()));
  protected readonly pieces = computed<Piece[]>(() => (this.item.hasValue() ? this.item.value().pieces ?? [] : []));
  protected readonly periods = [30, 90, 365];
  protected readonly period = signal(30);
  protected readonly usage = resource({
    params: () => ({ id: this.id(), days: this.period() }),
    loader: ({ params }) => this.service.usage(params.id, addDays(today(), 1 - params.days), today()),
  });
  protected readonly describing = signal(false);
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected readonly kind = signal<Kind>('ADDED');
  protected readonly quantity = signal('');
  protected readonly venue = signal('');
  protected readonly toVenue = signal('');
  protected readonly health = signal<Health>('GOOD');
  protected readonly toHealth = signal<Health>('TO_REPAIR');
  protected readonly reason = signal<Reason>('BROKEN');
  protected readonly day = signal(today());
  protected readonly note = signal('');
  protected readonly chosen = signal<number[]>([]);
  protected readonly bought = signal(today());
  protected readonly price = signal('');

  /** What there is at each place, the venues by name, then what has no fixed place. */
  protected readonly places = computed(() => {
    const by = new Map<string, Stock[]>();
    for (const s of this.item.hasValue() ? this.item.value().stock : []) by.set(s.venue ?? '', [...by.get(s.venue ?? '') ?? [], s]);
    return [...by].map(([venue, stock]) => ({ venue, stock }))
      .sort((a, b) => Number(!a.venue) - Number(!b.venue) || this.nameOf(a.venue).localeCompare(this.nameOf(b.venue)));
  });

  protected nameOf(venue: string): string {
    if (!venue) return t('equipment.nowhere');
    return (this.venues.hasValue() ? this.venues.value() : []).find(v => v.id === venue)?.name ?? '…';
  }

  /** What a line says, in words. */
  protected told(e: Entry): string {
    const health = e.health ? t(STATES[e.health]) : '';
    const said = `${t(ACTIONS[e.kind])}: ${e.quantity}${e.pieces?.length ? ` [${e.pieces.map(n => t('equipment.no', { n })).join(', ')}]` : ''}`;
    switch (e.kind) {
      case 'MAINTAINED': return e.cost == null ? t(ACTIONS.MAINTAINED) : `${t(ACTIONS.MAINTAINED)} (${money(e.cost, this.currency())})`;
      case 'HEALTH': return `${said} (${health} → ${t(STATES[e.toHealth!])})`;
      case 'COUNTED': return `${said} (${health}; ${t('equipment.before', { n: e.before ?? 0 })})`;
      case 'REMOVED': return `${said} (${health}; ${t(WHY[e.reason!])})`;
      case 'USED': return e.title ? `${said} (${e.title})` : said;
      default: return `${said} (${health})`;
    }
  }

  /** The places as they were called then. */
  protected placeOf(e: Entry): string {
    if (e.kind === 'MAINTAINED') return '';
    const from = e.venueName ?? t('equipment.nowhere');
    return e.kind === 'MOVED' ? `${from} → ${e.toVenueName ?? t('equipment.nowhere')}` : from;
  }

  protected change() {
    const kind = this.kind();
    const pieces = this.picking() ? this.chosen() : null;
    const quantity = pieces ? pieces.length : Number(this.quantity());
    if (pieces && !pieces.length) return this.error.set(t('equipment.needPiece'));
    const price = kind === 'ADDED' && this.owner() ? amount(this.price()) : null;
    if (price === undefined) return this.error.set(t('equipment.needAmount'));
    if (!pieces && this.quantity().trim() === '' || !Number.isInteger(quantity) || quantity < (kind === 'COUNTED' ? 0 : 1)) {
      this.error.set(t('equipment.needNumber'));
      return;
    }
    if (kind === 'MOVED' && this.venue() === this.toVenue() || kind === 'HEALTH' && this.health() === this.toHealth()) {
      this.error.set(t('equipment.same'));
      return;
    }
    const change: Change = {
      kind, quantity, venue: this.venue() || null, health: kind === 'USED' ? null : this.health(), note: this.note().trim() || null,
      toVenue: kind === 'MOVED' ? this.toVenue() || null : null, toHealth: kind === 'HEALTH' ? this.toHealth() : null,
      reason: kind === 'REMOVED' ? this.reason() : null, day: kind === 'USED' ? this.day() : null,
      ...(pieces && { pieces }), ...(kind === 'ADDED' && { bought: this.bought() || null }), ...(price != null && { price }),
    };
    return this.run(async () => {
      await this.service.change(this.id(), change);
      this.quantity.set('');
      this.note.set('');
      this.price.set('');
      this.chosen.set([]);
      this.done.set(t('equipment.saved'));
      this.item.reload();
      if (kind === 'USED') this.usage.reload();
    });
  }

  /** What the parts of the page tell each other: read again. */
  protected refresh() {
    this.error.set('');
    this.done.set(t('equipment.saved'));
    this.item.reload();
  }

  /** @param more what is typed of the rest; empty: none */
  protected describe(name: string, note: string, archived: boolean, more?: { labelled: boolean; months: string; years?: string }) {
    if (!name.trim()) return;
    const [months, years] = [Number(more?.months || 0), Number(more?.years || 0)];
    if (![months, years].every(n => Number.isInteger(n) && n >= 0)) return this.error.set(t('equipment.needNumber'));
    const rest = more && { labelled: more.labelled, maintenanceMonths: months, ...(more.years !== undefined && { lifeYears: years }) };
    return this.run(async () => {
      await this.service.describe(this.id(), { name: name.trim(), note, archived, ...rest });
      this.chosen.set([]);
      if (more?.labelled && this.kind() === 'COUNTED') this.kind.set('ADDED');
      this.describing.set(false);
      this.done.set(t('equipment.saved'));
      this.item.reload();
    });
  }

  protected remove() {
    return this.run(async () => {
      await this.service.remove(this.id());
      await this.router.navigate(['/equipment']);
    });
  }

  private async run(action: () => Promise<void>) {
    if (this.busy()) return;
    this.busy.set(true);
    this.error.set('');
    this.done.set('');
    try {
      await action();
    } catch (e) {
      const code = e instanceof HttpErrorResponse ? (e.error as { code?: string } | null)?.code : undefined;
      this.error.set(code === 'NotEnoughEquipment' ? t('equipment.notEnough') : problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
