import { bootstrapApplication } from '@angular/platform-browser';
import { appConfig } from './app/app.config';
import { App } from './app/app';

// the business's colours and header (its theme.css, as on its sign-in pages): after the app's styles, to override them
const theme = document.createElement('link');
theme.rel = 'stylesheet';
theme.href = '/brand/theme.css';
document.head.appendChild(theme);

// its icon in the browser's tab, once known to be there: else the platform's
const icon = new Image();
icon.onload = () => document.getElementById('favicon')?.setAttribute('href', icon.src);
icon.src = '/brand/favicon';

bootstrapApplication(App, appConfig)
  .catch((err) => console.error(err));
