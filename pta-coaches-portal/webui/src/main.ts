import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';

// the business's colours and header (its theme.css, as on its sign-in pages): after the app's styles, to override them
const theme = document.createElement('link');
theme.rel = 'stylesheet';
theme.href = '/brand/theme.css';
document.head.appendChild(theme);

bootstrapApplication(App, appConfig)
  .catch((err) => console.error(err));
