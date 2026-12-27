import { httpResource } from '@angular/common/http';
import { computed, inject, Injectable } from '@angular/core';

import { AuthService } from '../auth/auth.service';

import { CatalogueItem } from '../me/my-space.model';
import { t } from '../i18n/i18n';

/** The shop's catalogue (public). */
@Injectable({ providedIn: 'root' })
export class CatalogueService {
  readonly items = httpResource<CatalogueItem[]>(() => '/api/catalogue', { defaultValue: [] });

  /** Whether the shop takes payments online (otherwise: requests, confirmed by the coach). */
  private readonly payment = httpResource<{ online: boolean }>(() => '/api/catalogue/payment');
  readonly online = computed(() => this.payment.hasValue() && this.payment.value().online);

  private readonly auth = inject(AuthService);

  /** The trial (to newcomers only), then subscriptions, passes, programmes, packs of exercises, digital and physical products, in the catalogue's order. */
  readonly groups = computed(() => {
    const all = this.items.hasValue() ? this.items.value() : [];
    const trials = this.auth.newcomer() ? all.filter(i => i.trial) : [];
    const items = all.filter(i => !i.trial);
    return [
      { kind: 'TRIAL' as const, title: t('shop.trial'), intro: t('shop.trialIntro'), items: trials },
      { kind: 'SUBSCRIPTION' as const, title: t('shop.subscriptions'), intro: t('shop.subscriptionsIntro'), items: items.filter(i => i.kind === 'SUBSCRIPTION') },
      { kind: 'PASS' as const, title: t('shop.passes'), intro: t('shop.passesIntro'), items: items.filter(i => i.kind === 'PASS') },
      { kind: 'PROGRAM' as const, title: t('shop.programs'), intro: t('shop.programsIntro'), items: items.filter(i => i.kind === 'PROGRAM') },
      { kind: 'EXERCISES' as const, title: t('shop.exercises'), intro: t('shop.exercisesIntro'), items: items.filter(i => i.kind === 'EXERCISES') },
      { kind: 'DIGITAL' as const, title: t('shop.digital'), intro: t('shop.digitalIntro'), items: items.filter(i => i.kind === 'DIGITAL') },
      { kind: 'PRODUCT' as const, title: t('shop.products'), intro: t('shop.productsIntro'), items: items.filter(i => i.kind === 'PRODUCT') },
    ].filter(g => g.items.length > 0);
  });
}
