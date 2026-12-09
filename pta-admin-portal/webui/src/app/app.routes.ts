import { Routes } from '@angular/router';

import { BusinessPage } from './businesses/business-page';
import { BusinessesPage } from './businesses/businesses-page';
import { FeesPage } from './fees/fees-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'businesses' },
  { path: 'businesses', component: BusinessesPage, title: 'Businesses · Console' },
  { path: 'businesses/new', component: BusinessPage, title: 'New business · Console' },
  { path: 'businesses/:id', component: BusinessPage, title: 'Business · Console' },
  { path: 'fees', component: FeesPage, title: 'Fees · Console' },
  { path: '**', redirectTo: 'businesses' },
];
