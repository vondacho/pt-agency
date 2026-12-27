import { Component, input } from '@angular/core';

import { lang, t } from '../i18n/i18n';
import { inLang, ProgramExercise } from './programs.service';

/** How to do an exercise: its pictures, description, steps and video. */
@Component({
  selector: 'pta-exercise-details',
  templateUrl: './exercise-details.html',
  styleUrl: './exercise-details.scss',
})
export class ExerciseDetails {
  protected readonly t = t;
  protected readonly lang = lang;
  protected readonly inLang = inLang;

  readonly exercise = input.required<ProgramExercise>();
  /** The address of one of its pictures. */
  readonly picture = input.required<(exercise: string, picture: { name: string }) => string>();

  /** Each step on its line. */
  protected steps(text: string): string[] {
    return text.split('\n').map(s => s.trim()).filter(s => !!s);
  }
}
