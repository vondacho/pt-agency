import { httpResource } from '@angular/common/http';
import { computed, Injectable } from '@angular/core';

import { CatalogueItem } from '../me/my-space.model';
import { t } from '../i18n/i18n';

/** The shop's catalogue (public). */
@Injectable({ providedIn: 'root' })
export class CatalogueService {
  readonly items = httpResource<CatalogueItem[]>(() => '/api/catalogue', { defaultValue: [] });

  /** Whether the shop takes payments online (otherwise: requests, confirmed by the coach). */
  private readonly payment = httpResource<{ online: boolean }>(() => '/api/catalogue/payment');
  readonly online = computed(() => this.payment.hasValue() && this.payment.value().online);

  /** Subscriptions and passes, in the catalogue's order. */
  readonly groups = computed(() => {
    const items = this.items.hasValue() ? this.items.value() : [];
    return [
      { kind: 'SUBSCRIPTION' as const, title: t('shop.subscriptions'), intro: t('shop.subscriptionsIntro'), items: items.filter(i => i.kind === 'SUBSCRIPTION') },
      { kind: 'PASS' as const, title: t('shop.passes'), intro: t('shop.passesIntro'), items: items.filter(i => i.kind === 'PASS') },
    ].filter(g => g.items.length > 0);
  });
}
