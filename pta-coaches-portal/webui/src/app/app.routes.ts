import { Routes } from '@angular/router';

import { AgendaPage } from './agenda/agenda-page';
import { AgendaSessionPage } from './agenda/agenda-session-page';
import { AvailabilityPage } from './availability/availability-page';
import { GiftsPage } from './gifts/gifts-page';
import { InvitationsPage } from './invitations/invitations-page';
import { LibraryPage } from './library/library-page';
import { ProfilePage } from './profiles/profile-page';
import { MarketplacePage } from './library/marketplace-page';
import { ProgramPage } from './programs/program-page';
import { ProgramsPage } from './programs/programs-page';
import { ProfilesPage } from './profiles/profiles-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'agenda' },
  { path: 'agenda', component: AgendaPage, title: 'Agenda · Coach workspace' },
  { path: 'agenda/:day/:session', component: AgendaSessionPage, title: 'Session · Coach workspace' },
  { path: 'availability', component: AvailabilityPage, title: 'Availability · Coach workspace' },
  { path: 'library', component: LibraryPage, title: 'Library · Coach workspace' },
  { path: 'profiles', component: ProfilesPage, title: 'Profiles · Coach workspace' },
  { path: 'profiles/:customer', component: ProfilePage, title: 'Profile · Coach workspace' },
  { path: 'programs', component: ProgramsPage, title: 'Programmes · Coach workspace' },
  { path: 'programs/:id', component: ProgramPage, title: 'Programme · Coach workspace' },
  { path: 'marketplace', component: MarketplacePage, title: 'Marketplace · Coach workspace' },
  { path: 'invitations', component: InvitationsPage, title: 'Invitations · Coach workspace' },
  { path: 'gifts', component: GiftsPage, title: 'Gifts · Coach workspace' },
  { path: '**', redirectTo: 'agenda' },
];
