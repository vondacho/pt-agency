import type { StoreSettings } from './store.ts';

type Env = Record<string, string | undefined>;

function needed(env: Env, name: string): string {
  const value = env[name]?.trim();
  if (!value) throw new Error(`${name} is missing`);
  return value;
}

export function storeSettings(env: Env): StoreSettings {
  return {
    endpoint: needed(env, 'PTA_BACKUP_S3_ENDPOINT'), region: needed(env, 'PTA_BACKUP_S3_REGION'), bucket: needed(env, 'PTA_BACKUP_S3_BUCKET'),
    accessKey: needed(env, 'PTA_BACKUP_S3_ACCESS_KEY'), secretKey: needed(env, 'PTA_BACKUP_S3_SECRET_KEY'),
  };
}

export function settings(env: Env) {
  const recipient = needed(env, 'PTA_BACKUP_RECIPIENT');
  // the two halves look alike: the private one has nothing to do here
  if (!recipient.startsWith('age1')) throw new Error('PTA_BACKUP_RECIPIENT must be the public key (age1…), never the private one');
  const databases = (env.PTA_BACKUP_DATABASES?.trim() || 'pta zitadel').split(/\s+/);
  const odd = databases.find((d) => !/^[a-z][a-z0-9_]*$/.test(d));
  if (odd) throw new Error(`PTA_BACKUP_DATABASES: not a database's name: ${odd}`);
  return {
    databases, recipient, store: storeSettings(env),
    source: {
      host: needed(env, 'PTA_POSTGRESQL_HOST'), port: Number(env.PTA_POSTGRESQL_PORT || 5432),
      user: env.PTA_BACKUP_DB_USER || 'backup', password: needed(env, 'PTA_BACKUP_DB_PASSWORD'),
    },
  };
}
