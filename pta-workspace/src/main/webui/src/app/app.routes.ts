import { Routes } from '@angular/router';

import { AgendaPage } from './agenda/agenda-page';
import { AvailabilityPage } from './availability/availability-page';
import { LibraryPage } from './library/library-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'agenda' },
  { path: 'agenda', component: AgendaPage, title: 'Agenda · Coach workspace' },
  { path: 'availability', component: AvailabilityPage, title: 'Availability · Coach workspace' },
  { path: 'library', component: LibraryPage, title: 'Library · Coach workspace' },
  { path: '**', redirectTo: 'agenda' },
];
