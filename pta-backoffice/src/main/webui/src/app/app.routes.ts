import { Routes } from '@angular/router';

import { ArticleFormPage } from './articles/article-form-page';
import { ArticlesPage } from './articles/articles-page';
import { CustomerPage } from './customers/customer-page';
import { CustomersPage } from './customers/customers-page';
import { RequestsPage } from './requests/requests-page';
import { SessionFormPage } from './sessions/session-form-page';
import { SessionsPage } from './sessions/sessions-page';
import { PaymentsPage } from './payments/payments-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'requests' },
  { path: 'articles', component: ArticlesPage, title: 'Articles · Back office' },
  { path: 'articles/new', component: ArticleFormPage, title: 'New article · Back office' },
  { path: 'articles/:id', component: ArticleFormPage, title: 'Article · Back office' },
  { path: 'requests', component: RequestsPage, title: 'Desk requests · Back office' },
  { path: 'customers', component: CustomersPage, title: 'Customers · Back office' },
  { path: 'customers/:id', component: CustomerPage, title: 'Customer · Back office' },
  { path: 'sessions', component: SessionsPage, title: 'Sessions · Back office' },
  { path: 'sessions/new', component: SessionFormPage, title: 'New session · Back office' },
  { path: 'sessions/:id', component: SessionFormPage, title: 'Session · Back office' },
  { path: 'payments', component: PaymentsPage, title: 'Payments · Back office' },
  { path: '**', redirectTo: 'requests' },
];
