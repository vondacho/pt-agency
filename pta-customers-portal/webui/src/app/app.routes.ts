import { inject } from '@angular/core';
import { CanActivateFn, Router, Routes } from '@angular/router';

import { HomePage } from './home/home-page';
import { InfoPage } from './info/info-page';
import { CompleteProfilePage } from './me/complete-profile-page';
import { ProfilePage } from './me/profile-page';
import { SessionsPage } from './sessions/sessions-page';
import { PaymentPage } from './shop/payment-page';
import { ShopPage } from './shop/shop-page';

/** The planning used to live at the root: links with its parameters still lead to it. */
export const legacyPlanningLinks: CanActivateFn = route => {
  const params = route.queryParams;
  return 'view' in params || 'date' in params || 'from' in params
    ? inject(Router).createUrlTree(['/sessions'], { queryParams: params })
    : true;
};

/** Titles are message keys, translated by I18nTitleStrategy. */
export const routes: Routes = [
  { path: '', component: HomePage, canActivate: [legacyPlanningLinks], title: 'titles.home' },
  { path: 'book', loadComponent: () => import('./book/book-page').then(m => m.BookPage), title: 'titles.book' },
  { path: 'sessions', component: SessionsPage, title: 'titles.sessions' },
  { path: 'venues', loadComponent: () => import('./venues/venues-page').then(m => m.VenuesPage), title: 'titles.venues' },
  { path: 'shop', component: ShopPage, title: 'titles.shop' },
  { path: 'shop/payment', component: PaymentPage, title: 'titles.payment' },
  { path: 'me/profile', component: ProfilePage, title: 'titles.profile' },
  { path: 'me/close', loadComponent: () => import('./account/close-account-page').then(m => m.CloseAccountPage), title: 'titles.close' },
  { path: 'me/complete', component: CompleteProfilePage, title: 'titles.complete' },
  { path: 'me/training', loadComponent: () => import('./training/training-profile-page').then(m => m.TrainingProfilePage), title: 'titles.training' },
  { path: 'me/programs', loadComponent: () => import('./training/program-page').then(m => m.ProgramPage), title: 'titles.programs' },
  { path: 'me/library', loadComponent: () => import('./library/library-page').then(m => m.LibraryPage), title: 'titles.library' },
  { path: 'invitation', loadComponent: () => import('./invitation/invitation-page').then(m => m.InvitationPage), title: 'titles.invitation' },
  { path: 'gift', loadComponent: () => import('./gift/gift-page').then(m => m.GiftPage), title: 'titles.gift' },
  { path: 'contact', component: InfoPage, data: { topic: 'contact' }, title: 'titles.contact' },
  { path: 'terms', component: InfoPage, data: { topic: 'terms' }, title: 'titles.terms' },
  { path: 'privacy', component: InfoPage, data: { topic: 'privacy' }, title: 'titles.privacy' },
  { path: '**', redirectTo: '' },
];
