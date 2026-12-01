import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';
import { brand } from '../brand/brand';
import { t } from '../i18n/i18n';

export type InfoTopic = 'contact' | 'terms' | 'privacy';

/** The agency's contact, terms of use and privacy policy. */
@Component({
  selector: 'pta-info-page',
  imports: [RouterLink],
  templateUrl: './info-page.html',
  styleUrl: './info-page.scss',
})
export class InfoPage {
  protected readonly t = t;
  protected readonly brand = brand;
  readonly topic = input.required<InfoTopic>();
}
