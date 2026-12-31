import { expect, it } from 'vitest';
import { settings } from '../src/settings.ts';

const env = {
  PTA_POSTGRESQL_HOST: '10.0.0.10', PTA_BACKUP_DB_PASSWORD: 'p', PTA_BACKUP_RECIPIENT: 'age1abc',
  PTA_BACKUP_S3_ENDPOINT: 'https://s3.example.ch', PTA_BACKUP_S3_REGION: 'r', PTA_BACKUP_S3_BUCKET: 'b', PTA_BACKUP_S3_ACCESS_KEY: 'k', PTA_BACKUP_S3_SECRET_KEY: 's',
};

it('backs up the two databases', () => {
  expect(settings(env)).toMatchObject({ databases: ['pta', 'zitadel'], source: { user: 'backup', port: 5432 } });
});
it('says what is missing, by name only', () => {
  expect(() => settings({ ...env, PTA_BACKUP_S3_SECRET_KEY: ' ' })).toThrow('PTA_BACKUP_S3_SECRET_KEY is missing');
});
it('never takes the private key, nor repeats it', () => {
  expect(() => settings({ ...env, PTA_BACKUP_RECIPIENT: 'AGE-SECRET-KEY-1XYZ' })).toThrow(/^(?!.*XYZ).*public key/);
});
it('refuses an odd database name', () => {
  expect(() => settings({ ...env, PTA_BACKUP_DATABASES: 'pta; --help' })).toThrow('not a database');
});
