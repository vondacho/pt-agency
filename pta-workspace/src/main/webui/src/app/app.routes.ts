import { Routes } from '@angular/router';

import { AgendaPage } from './agenda/agenda-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'agenda' },
  { path: 'agenda', component: AgendaPage, title: 'Agenda · Coach workspace' },
  { path: '**', redirectTo: 'agenda' },
];
