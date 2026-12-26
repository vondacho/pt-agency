import { provideHttpClient, withFetch, withInterceptors } from '@angular/common/http';
import { ApplicationConfig, provideBrowserGlobalErrorListeners } from '@angular/core';
import {
  PreloadAllModules, provideRouter, TitleStrategy, withComponentInputBinding, withNavigationErrorHandler, withPreloading,
} from '@angular/router';

import { ptaRequestHeader } from './api';
import { routes } from './app.routes';
import { I18nTitleStrategy } from './i18n/i18n-title.strategy';
import { loadInFull } from './load-in-full';

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideRouter(routes, withComponentInputBinding(), withPreloading(PreloadAllModules), withNavigationErrorHandler(loadInFull)),
    provideHttpClient(withFetch(), withInterceptors([ptaRequestHeader])),
    { provide: TitleStrategy, useClass: I18nTitleStrategy },
  ],
};
