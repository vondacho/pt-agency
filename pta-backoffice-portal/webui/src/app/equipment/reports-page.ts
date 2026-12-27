import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, resource, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, problemDetail } from '../api';
import { t } from '../i18n/i18n';
import { VenuesService } from '../venues/venues.service';
import { Change, EquipmentService, Health, HEALTHS, Reason, REASONS, Report, STATES, WHY } from './equipment.service';
import { PiecePicker } from './piece-picker';

type Outcome = 'HEALTH' | 'REMOVED' | 'NOTHING';

/** What coaches found damaged or missing: the staff settle each, with the change of the counts it leads to. */
@Component({
  selector: 'pta-equipment-reports-page',
  imports: [PiecePicker, RouterLink],
  template: `
    <p><a routerLink="/equipment">‹ {{ t('equipment.back') }}</a></p>
    <div class="page-head"><h1>{{ t('equipment.reports') }}</h1></div>
    <p class="muted">{{ t('equipment.reportsLead') }}</p>
    @if (error(); as message) { <p class="message is-kept" role="alert">{{ message }}</p> }
    @if (done(); as message) { <p class="message is-ok is-kept" role="status">{{ message }}</p> }

    @if (reports.error()) {
      <p class="message" role="alert">{{ t('equipment.unavailable') }}</p>
    } @else if (reports.isLoading() && !reports.value().length) {
      <p class="muted">{{ t('common.loading') }}</p>
    } @else {
      @for (r of reports.value(); track r.id) {
        <section class="panel" [attr.data-report]="r.id">
          <div class="page-head">
            <h2><a [routerLink]="['/equipment', r.equipment]">{{ names().get(r.equipment) ?? '…' }}</a>
              <span class="badge is-caution">{{ t(r.problem === 'DAMAGED' ? 'equipment.damaged' : 'equipment.missing') }}: {{ r.quantity }}</span></h2>
            @if (settling() !== r.id) { <button type="button" class="button" [disabled]="busy()" (click)="open(r)">{{ t('equipment.settle') }}</button> }
          </div>
          @if (r.note) { <p>{{ r.note }}</p> }
          <p class="muted">{{ r.title }}, {{ day(r.day) }} · {{ r.venueName ?? t('equipment.nowhere') }} · {{ r.by }}</p>
          @if (settling() === r.id) {
            <form (submit)="$event.preventDefault(); settle(r)">
              <div class="form">
                <label class="field"><span>{{ t('equipment.outcome') }}</span>
                  <select name="outcome" (change)="outcome.set($any($event.target).value)">
                    <option value="HEALTH" [selected]="outcome() === 'HEALTH'">{{ t('equipment.is.TO_REPAIR') }}</option>
                    <option value="REMOVED" [selected]="outcome() === 'REMOVED'">{{ t('equipment.do.REMOVED') }}</option>
                    <option value="NOTHING" [selected]="outcome() === 'NOTHING'">{{ t('equipment.nothingWrong') }}</option>
                  </select></label>
                @if (outcome() !== 'NOTHING') {
                  @if (!pieces()) { <label class="field"><span>{{ t('equipment.number') }}</span>
                    <input type="number" name="quantity" min="1" max="10000" step="1" [value]="quantity()" (input)="quantity.set($any($event.target).value)"></label> }
                  <label class="field"><span>{{ t('equipment.where') }}</span>
                    <select name="venue" (change)="venue.set($any($event.target).value); chosen.set([])">
                      <option value="" [selected]="!venue()">{{ t('equipment.nowhere') }}</option>
                      @for (v of venues.value(); track v.id) { <option [value]="v.id" [selected]="v.id === venue()">{{ v.name }}</option> }
                    </select></label>
                  <label class="field"><span>{{ t('equipment.was') }}</span>
                    <select name="health" (change)="health.set($any($event.target).value); chosen.set([])">
                      @for (h of healths(); track h) { <option [value]="h" [selected]="h === health()">{{ t(states[h]) }}</option> }
                    </select></label>
                  @if (outcome() === 'REMOVED') {
                    <label class="field"><span>{{ t('equipment.reason') }}</span>
                      <select name="reason" (change)="reason.set($any($event.target).value)">
                        @for (x of reasons; track x) { <option [value]="x" [selected]="x === reason()">{{ t(why[x]) }}</option> }
                      </select></label>
                  }
                }
              </div>
              @if (outcome() !== 'NOTHING' && pieces(); as its) { <pta-piece-picker [pieces]="its" [venue]="venue()" [health]="healthNow()" [(chosen)]="chosen" /> }
              <div class="actions">
                <button type="submit" class="button is-primary" [disabled]="busy()">{{ t('common.save') }}</button>
                <button type="button" class="button" [disabled]="busy()" (click)="settling.set(null)">{{ t('venues.close') }}</button>
              </div>
            </form>
          }
        </section>
      } @empty { <p class="empty">{{ t('equipment.noReport') }}</p> }
    }
  `,
  styles: '.panel { margin-bottom: 1rem; } .field { min-width: 0; } select { width: 100%; min-width: 0; } h2 .badge { margin-left: 0.5rem; vertical-align: middle; }',
})
export class ReportsPage {
  private readonly service = inject(EquipmentService);
  protected readonly venues = inject(VenuesService).venues;
  protected readonly reports = this.service.openReports();
  private readonly kinds = resource({ loader: () => this.service.list() });
  protected readonly names = computed(() => new Map((this.kinds.hasValue() ? this.kinds.value() : []).map(e => [e.id, e.name])));

  protected readonly t = t;
  protected readonly day = day;
  protected readonly states = STATES;
  protected readonly why = WHY;
  protected readonly reasons = REASONS;
  protected readonly busy = signal(false);
  protected readonly error = signal('');
  protected readonly done = signal('');

  protected readonly settling = signal<string | null>(null);
  protected readonly outcome = signal<Outcome>('HEALTH');
  protected readonly quantity = signal('');
  protected readonly venue = signal('');
  protected readonly health = signal<Health>('GOOD');
  protected readonly reason = signal<Reason>('BROKEN');
  /** what is to repair cannot become so again */
  protected readonly healths = computed(() => HEALTHS.filter(h => this.outcome() === 'REMOVED' || h !== 'TO_REPAIR'));

  /** the one kept when it fits what is decided */
  protected readonly healthNow = computed(() => (this.healths().includes(this.health()) ? this.health() : 'GOOD'));
  /** when each has a number: which ones is asked, not how many */
  protected readonly pieces = computed(() => {
    const id = this.reports.value().find(r => r.id === this.settling())?.equipment;
    const kind = (this.kinds.hasValue() ? this.kinds.value() : []).find(e => e.id === id);
    return kind?.labelled ? kind.pieces ?? [] : null;
  });
  protected readonly chosen = signal<number[]>([]);

  /** As the report says: damaged is to repair, missing is lost. */
  protected open(r: Report) {
    this.error.set('');
    this.done.set('');
    this.outcome.set(r.problem === 'DAMAGED' ? 'HEALTH' : 'REMOVED');
    this.reason.set(r.problem === 'DAMAGED' ? 'BROKEN' : 'LOST');
    this.quantity.set(String(r.quantity));
    this.venue.set((this.venues.hasValue() ? this.venues.value() : []).some(v => v.id === r.venue) ? r.venue! : '');
    this.health.set('GOOD');
    this.chosen.set([]);
    this.settling.set(r.id);
  }

  protected async settle(r: Report) {
    if (this.busy()) return;
    this.error.set('');
    this.done.set('');
    const outcome = this.outcome();
    const pieces = this.pieces() && this.chosen();
    if (outcome !== 'NOTHING' && pieces && !pieces.length) return this.error.set(t('equipment.needPiece'));
    const quantity = pieces ? pieces.length : Number(this.quantity());
    if (outcome !== 'NOTHING' && (!Number.isInteger(quantity) || quantity < 1)) return this.error.set(t('equipment.needNumber'));
    const change: Change | null = outcome === 'NOTHING' ? null : {
      kind: outcome, quantity, venue: this.venue() || null, health: this.healthNow(), note: r.note ?? null,
      toHealth: outcome === 'HEALTH' ? 'TO_REPAIR' : null, reason: outcome === 'REMOVED' ? this.reason() : null,
      ...(pieces && { pieces }),
    };
    this.busy.set(true);
    try {
      await this.service.settle(r.id, change);
      this.settling.set(null);
      this.done.set(t('equipment.settled'));
      this.reports.reload();
      this.kinds.reload();
    } catch (e) {
      const code = e instanceof HttpErrorResponse ? (e.error as { code?: string } | null)?.code : undefined;
      this.error.set(code === 'NotEnoughEquipment' ? t('equipment.notEnough') : problemDetail(e));
    } finally {
      this.busy.set(false);
    }
  }
}
