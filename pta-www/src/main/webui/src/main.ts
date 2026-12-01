import { bootstrapApplication } from '@angular/platform-browser';

import { appConfig } from './app/app.config';
import { App } from './app/app';
import { loadBrand } from './app/brand/brand';
import { configure } from './app/i18n/i18n';

// This instance's colours (overrides of the design tokens of styles.scss, see BrandAssets): after the app's styles.
const theme = document.createElement('link');
theme.rel = 'stylesheet';
theme.href = '/brand/theme.css';
document.head.appendChild(theme);

/** The instance's brand first: its languages, name and pictures are known before the first page shows. */
loadBrand().then(brand => {
  configure(brand.languages, brand.defaultLanguage);
  const root = document.documentElement;
  if (brand.banner) root.style.setProperty('--brand-banner', `url("${brand.banner}")`);
  if (brand.favicon) document.getElementById('favicon')?.setAttribute('href', brand.favicon);
  return bootstrapApplication(App, appConfig);
}).catch(err => console.error(err));
