type Env = Record<string, string | undefined>;

function needed(env: Env, name: string): string {
  const value = env[name]?.trim();
  if (!value) throw new Error(`${name} is missing`);
  return value;
}

export type Settings = ReturnType<typeof settings>;
export type MailSettings = Settings['mail'];

export function settings(env: Env) {
  const account = '/var/run/secrets/kubernetes.io/serviceaccount';
  const topic = needed(env, 'PTA_NTFY_TOPIC');
  // whoever guesses the name reads the alerts
  if (!/^[\w-]{12,64}$/.test(topic)) throw new Error('PTA_NTFY_TOPIC must be 12 to 64 letters and digits, hard to guess');
  const timeZone = env.PTA_WATCH_TIME_ZONE || 'UTC';
  new Intl.DateTimeFormat('en', { timeZone });
  return {
    cluster: {
      url: env.PTA_WATCH_KUBERNETES_URL || 'https://kubernetes.default.svc', namespace: env.PTA_WATCH_NAMESPACE || 'pta',
      tokenFile: env.PTA_WATCH_KUBERNETES_TOKEN_FILE || `${account}/token`,
      services: needed(env, 'PTA_WATCH_SERVICES').split(/\s+/),
    },
    nats: needed(env, 'PTA_WATCH_NATS_URL'),
    database: {
      host: needed(env, 'PTA_POSTGRESQL_HOST'), port: Number(env.PTA_POSTGRESQL_PORT || 5432), database: 'pta',
      user: env.PTA_WATCH_DB_USER || 'watch', password: needed(env, 'PTA_WATCH_DB_PASSWORD'),
    },
    mail: {
      host: needed(env, 'PTA_SMTP_HOST'), port: Number(env.PTA_SMTP_PORT || 587), startTls: env.PTA_SMTP_STARTTLS !== 'false',
      user: needed(env, 'PTA_SMTP_USER'), password: needed(env, 'PTA_SMTP_PASSWORD'), from: needed(env, 'PTA_SMTP_FROM'),
    },
    to: needed(env, 'PTA_WATCH_TO'),
    ntfy: { url: env.PTA_NTFY_URL || 'https://ntfy.sh', topic },
    playbook: env.PTA_WATCH_PLAYBOOK || 'https://github.com/vondacho/pt-agency/blob/main/deploy/PLAYBOOK.md#14-an-alert-came',
    timeZone,
  };
}
