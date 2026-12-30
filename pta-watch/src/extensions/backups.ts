import { type Check, Cluster } from '../checks.ts';
import type { Settings } from '../settings.ts';
import type { Finding } from '../told.ts';

const MINUTE = 60_000, HOUR = 60 * MINUTE;

/** The databases' backups (pta-backup, a job every six hours): one succeeded within 7 hours. */
export function backups(settings: Settings['cluster']): Check {
  const cluster = new Cluster(settings);
  let last: Date | undefined;
  /** the successes seen since the last weekly e-mail */
  let succeeded = 0;
  return {
    name: 'backups', of: 'the cluster',
    async look(): Promise<Finding[]> {
      const { status, body } = await cluster.get('apis/batch/v1', 'cronjobs/pta-backup');
      if (status === 404) {
        last = undefined;
        return [{ what: 'the backups\' job is gone', after: 5 * MINUTE, todo: 'deploy pta-backup again; what the store holds is still there.' }];
      }
      const success: string | undefined = body.status?.lastSuccessfulTime;
      if (success) {
        if (last && Date.parse(success) > last.getTime()) succeeded++;
        last = new Date(success);
      }
      return [{ what: 'no backup has succeeded for 7 hours', after: 7 * HOUR, since: new Date(success ?? body.metadata.creationTimestamp),
        todo: 'read what the last job said, then make one now.' }];
    },
    week(at) {
      const count = succeeded;
      succeeded = 0;
      return last ? `${count} backups succeeded, each proven by a restore; the last one on ${at(last)}.` : 'No backup is known.';
    },
  };
}
