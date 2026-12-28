import { HttpClient } from '@angular/common/http';
import { Component, effect, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';

import { GiftService } from '../gift/gift.service';
import { InvitationService, Offer, Outcome } from '../invitation/invitation.service';
import { AuthService } from '../auth/auth.service';
import { problemDetail } from '../sessions/booking-actions.service';
import { ThemeService } from '../theme/theme.service';
import { t } from '../i18n/i18n';
import { translated } from '../i18n/translated';

/**
 * The last step of signing up: the participant's details the agency needs (birth date, gender, phone, address). The
 * account gives the names and the e-mail. Once saved, the account is linked to its participant and pta-www signs in
 * again (silently) to take the link into account. Who comes with an invitation chooses their free session here; with a
 * gift, it is added too.
 */
@Component({
  selector: 'pta-complete-profile-page',
  imports: [ReactiveFormsModule, RouterLink],
  templateUrl: './complete-profile-page.html',
  styleUrl: './profile-page.scss',
})
export class CompleteProfilePage {
  protected readonly t = t;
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

  private readonly invitations = inject(InvitationService);
  protected readonly gifts = inject(GiftService);
  protected readonly translated = translated;
  /** the invitation they came with; its state unknown until read */
  protected readonly offer = signal<Offer | null>(null);
  protected readonly offerFailed = signal(false);
  /** the free session chosen */
  protected readonly session = signal('');

  constructor() {
    let asked = false;
    effect(() => {
      if (asked || !this.loaded() || !this.me().authenticated || this.me().linked || !this.invitations.token()) return;
      asked = true;
      void this.readOffer();
    });
  }

  protected async readOffer() {
    this.offerFailed.set(false);
    try {
      const offer = await this.invitations.lookUp(this.invitations.token()!);
      if (offer.state !== 'SENT') this.invitations.forget();
      this.offer.set(offer);
      if (offer.sessions.length === 1) this.session.set(offer.sessions[0].id);
    } catch {
      this.offerFailed.set(true);
    }
  }

  protected invalid(name: keyof typeof this.form.controls): boolean {
    const control = this.form.controls[name];
    return control.invalid && (control.touched || control.dirty);
  }

  protected async save() {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.error.set(t('complete.missing'));
      return;
    }
    // the sessions it offered are all gone: registered without it, the business is to be asked
    if (this.offer()?.sessions.length === 0) this.invitations.forget();
    const token = this.invitations.token();
    if (token && !this.session()) {
      // still being read, or not read: registering now would lose the free session
      this.error.set(t(this.offer() ? 'invitation.choose' : 'invitation.unavailable'));
      return;
    }
    const gift = this.gifts.token();
    const v = this.form.getRawValue();
    this.saving.set(true);
    this.error.set('');
    try {
      const { invitation, gift: gifted } = await firstValueFrom(this.http.post<{ invitation?: Outcome; gift?: Outcome }>('/api/me/participant', {
        salutation: v.salutation || null, birth: v.birth, gender: v.gender, phone: v.phone || null,
        delivery: { streetNo: v.streetNo || null, zip: v.zip, city: v.city, country: v.country },
        ...(token ? { invitation: { token, session: this.session() } } : {}),
        ...(gift ? { gift } : {}),
      }));
      if (token && invitation) this.invitations.settled(token, this.session(), invitation);
      if (gift && gifted) this.gifts.settled(gift, gifted);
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
