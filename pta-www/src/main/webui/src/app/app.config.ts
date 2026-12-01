import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import { provideRouter, TitleStrategy, withComponentInputBinding } from '@angular/router';

import { routes } from './app.routes';
import { I18nTitleStrategy } from './i18n/i18n-title.strategy';
import { ptaRequestHeader } from './sessions/booking-actions.service';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding()),
    provideHttpClient(withFetch(), withInterceptors([ptaRequestHeader])),
    { provide: TitleStrategy, useClass: I18nTitleStrategy },
  ],
};
