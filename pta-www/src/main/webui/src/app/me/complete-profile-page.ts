import { HttpClient } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { AuthService } from '../auth/auth.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { ThemeService } from '../theme/theme.service';

/**
 * The last step of signing up: the participant's details the agency needs (birth date, gender, phone, address). The
 * account gives the names and the e-mail. Once saved, the account is linked to its participant and pta-www signs in
 * again (silently) to take the link into account.
 */
@Component({
  selector: 'pta-complete-profile-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './complete-profile-page.html',
  styleUrl: './profile-page.scss',
})
export class CompleteProfilePage {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  protected readonly themes = inject(ThemeService);
  private readonly fb = inject(FormBuilder).nonNullable;

  protected readonly me = this.auth.me;
  protected readonly loaded = this.auth.loaded;
  protected readonly saving = signal(false);
  protected readonly error = signal('');
  protected readonly today = new Date().toISOString().slice(0, 10);

  protected readonly form = this.fb.group({
    salutation: [''],
    birth: ['', Validators.required],
    gender: ['', Validators.required],
    phone: [''],
    streetNo: [''],
    zip: ['', Validators.required],
    city: ['', Validators.required],
    country: ['CH', Validators.required],
  });

  protected invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.invalid && (control.touched || control.dirty);
  }

  protected async save() {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.error.set('Please give your birth date, your gender and your address (postcode, town, country).');
      return;
    }
    const v = this.form.getRawValue();
    this.saving.set(true);
    this.error.set('');
    try {
      await firstValueFrom(this.http.post('/api/me/participant', {
        salutation: v.salutation || null, birth: v.birth, gender: v.gender, phone: v.phone || null,
        delivery: { streetNo: v.streetNo || null, zip: v.zip, city: v.city, country: v.country },
      }));
      // pta-www's session still has the token without the link: end it, then sign in again (silently)
      await firstValueFrom(this.http.post('/api/me/session/refresh', null));
      this.navigate(this.themes.signInUrl());
    } catch (e) {
      this.error.set(problemDetail(e));
      this.saving.set(false);
    }
  }

  /** A full-page navigation (the sign-in goes through the server). */
  protected navigate(url: string) {
    window.location.assign(url);
  }
}
