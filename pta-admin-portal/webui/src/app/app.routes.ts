import { Routes } from '@angular/router';

import { BusinessPage } from './businesses/business-page';
import { BusinessesPage } from './businesses/businesses-page';
import { FeesPage } from './fees/fees-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'businesses' },
  { path: 'businesses', component: BusinessesPage, title: 'Businesses · Admin console' },
  { path: 'businesses/new', component: BusinessPage, title: 'New business · Admin console' },
  { path: 'businesses/:id', component: BusinessPage, title: 'Business · Admin console' },
  { path: 'fees', component: FeesPage, title: 'Fees · Admin console' },
  { path: '**', redirectTo: 'businesses' },
];
