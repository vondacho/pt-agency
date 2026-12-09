import { serve } from '@pta/portal-kit';
import { createApp } from './app.ts';
import { config } from './config.ts';

const settings = config();
const { app } = createApp(settings);
const development = process.env.NODE_ENV !== 'production';
serve(app, {
  name: 'pta-backoffice-portal',
  port: settings.port,
  host: development ? 'localhost' : '0.0.0.0',
  managementPort: settings.managementPort,
  managementHost: development ? 'localhost' : '0.0.0.0',
});
