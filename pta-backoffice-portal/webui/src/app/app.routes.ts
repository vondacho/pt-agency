import { Routes } from '@angular/router';

import { ArticleFormPage } from './articles/article-form-page';
import { ArticlesPage } from './articles/articles-page';
import { BrandPage } from './brand/brand-page';
import { CoachesPage } from './coaches/coaches-page';
import { CustomerPage } from './customers/customer-page';
import { CustomersPage } from './customers/customers-page';
import { RequestsPage } from './requests/requests-page';
import { SessionFormPage } from './sessions/session-form-page';
import { SessionsPage } from './sessions/sessions-page';
import { MarketplacePage } from './marketplace/marketplace-page';
import { VenuesPage } from './venues/venues-page';
import { PaymentsPage } from './payments/payments-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'requests' },
  { path: 'articles', component: ArticlesPage, title: 'titles.articles' },
  { path: 'articles/new', component: ArticleFormPage, title: 'titles.newArticle' },
  { path: 'articles/:id', component: ArticleFormPage, title: 'titles.article' },
  { path: 'requests', component: RequestsPage, title: 'titles.requests' },
  { path: 'customers', component: CustomersPage, title: 'titles.customers' },
  { path: 'customers/:id', component: CustomerPage, title: 'titles.customer' },
  { path: 'sessions', component: SessionsPage, title: 'titles.sessions' },
  { path: 'sessions/new', component: SessionFormPage, title: 'titles.newSession' },
  { path: 'sessions/:id', component: SessionFormPage, title: 'titles.session' },
  { path: 'coaches', component: CoachesPage, title: 'titles.coaches' },
  { path: 'venues', component: VenuesPage, title: 'titles.venues' },
  { path: 'payments', component: PaymentsPage, title: 'titles.payments' },
  { path: 'marketplace', component: MarketplacePage, title: 'titles.marketplace' },
  { path: 'brand', component: BrandPage, title: 'titles.brand' },
  { path: '**', redirectTo: 'requests' },
];
