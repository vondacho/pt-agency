import { Routes } from '@angular/router';

import { RequestsPage } from './requests/requests-page';

/** The first page is in the first load; the others are fetched apart, in the background once it is shown (app.config). */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'requests' },
  { path: 'articles', loadComponent: () => import('./articles/articles-page').then(m => m.ArticlesPage), title: 'titles.articles' },
  { path: 'articles/new', loadComponent: () => import('./articles/article-form-page').then(m => m.ArticleFormPage), title: 'titles.newArticle' },
  { path: 'articles/:id', loadComponent: () => import('./articles/article-form-page').then(m => m.ArticleFormPage), title: 'titles.article' },
  { path: 'requests', component: RequestsPage, title: 'titles.requests' },
  { path: 'customers', loadComponent: () => import('./customers/customers-page').then(m => m.CustomersPage), title: 'titles.customers' },
  { path: 'invitations', loadComponent: () => import('./invitations/invitations-page').then(m => m.InvitationsPage), title: 'titles.invitations' },
  { path: 'gifts', loadComponent: () => import('./gifts/gifts-page').then(m => m.GiftsPage), title: 'titles.gifts' },
  { path: 'rewards', loadComponent: () => import('./rewards/rewards-page').then(m => m.RewardsPage), title: 'titles.rewards' },
  { path: 'customers/:id', loadComponent: () => import('./customers/customer-page').then(m => m.CustomerPage), title: 'titles.customer' },
  { path: 'sessions', loadComponent: () => import('./sessions/sessions-page').then(m => m.SessionsPage), title: 'titles.sessions' },
  { path: 'sessions/new', loadComponent: () => import('./sessions/session-form-page').then(m => m.SessionFormPage), title: 'titles.newSession' },
  { path: 'sessions/:id', loadComponent: () => import('./sessions/session-form-page').then(m => m.SessionFormPage), title: 'titles.session' },
  { path: 'coaches', loadComponent: () => import('./coaches/coaches-page').then(m => m.CoachesPage), title: 'titles.coaches' },
  { path: 'team', loadComponent: () => import('./team/team-page').then(m => m.TeamPage), title: 'titles.team' },
  { path: 'venues', loadComponent: () => import('./venues/venues-page').then(m => m.VenuesPage), title: 'titles.venues' },
  { path: 'equipment', loadComponent: () => import('./equipment/equipment-page').then(m => m.EquipmentPage), title: 'titles.equipment' },
  { path: 'equipment/needs', loadComponent: () => import('./equipment/needs-page').then(m => m.NeedsPage), title: 'titles.equipment' },
  { path: 'equipment/reports', loadComponent: () => import('./equipment/reports-page').then(m => m.ReportsPage), title: 'titles.equipment' },
  { path: 'equipment/:id/labels', loadComponent: () => import('./equipment/labels-page').then(m => m.LabelsPage), title: 'titles.equipment' },
  { path: 'equipment/:id', loadComponent: () => import('./equipment/equipment-item-page').then(m => m.EquipmentItemPage), title: 'titles.equipment' },
  { path: 'payments', loadComponent: () => import('./payments/payments-page').then(m => m.PaymentsPage), title: 'titles.payments' },
  { path: 'marketplace', loadComponent: () => import('./marketplace/marketplace-page').then(m => m.MarketplacePage), title: 'titles.marketplace' },
  { path: 'brand', loadComponent: () => import('./brand/brand-page').then(m => m.BrandPage), title: 'titles.brand' },
  { path: '**', redirectTo: 'requests' },
];
