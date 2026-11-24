import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

export type InfoTopic = 'contact' | 'terms' | 'privacy';

/** The agency's contact, terms of use and privacy policy. */
@Component({
  selector: 'pta-info-page',
  imports: [RouterLink],
  templateUrl: './info-page.html',
  styleUrl: './info-page.scss',
})
export class InfoPage {
  readonly topic = input.required<InfoTopic>();
}
