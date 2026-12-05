import { Component, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { day, problemDetail } from '../api';
import { Key, t } from '../i18n/i18n';
import { Program, ProgramsService } from './programs.service';

/** The business's programmes: its templates, and its clients' programmes, newest first. */
@Component({
  selector: 'pta-programs-page',
  imports: [RouterLink],
  templateUrl: './programs-page.html',
})
export class ProgramsPage {
  private readonly service = inject(ProgramsService);
  protected readonly t = t;
  protected readonly day = day;
  protected readonly templates = signal<Program[] | null>(null);
  protected readonly clients = signal<Program[] | null>(null);
  protected readonly error = signal<string | null>(null);

  constructor() {
    this.service.list()
      .then(all => {
        this.templates.set(all.filter(p => !p.customer));
        this.clients.set(all.filter(p => !!p.customer));
      })
      .catch(e => this.error.set(problemDetail(e)));
  }

  protected statusName(p: Program): string {
    return t(`programs.status.${p.status}` as Key);
  }
}
