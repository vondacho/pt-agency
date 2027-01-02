/**
 * Lets in again someone who lost their phone, from the server: for the platform's last operator, whom nobody can help
 * from the console. Every second factor of the account is removed, and the account unlocked; its password stays.
 *
 *   ZITADEL_URL=https://… ZITADEL_TOKEN_FILE=<PAT of the setup account> \
 *     npx tsx pta-auth/zitadel/setup/lost-phone.ts <e-mail address, or login name>
 */
import { type ZitadelApi, ZitadelPeople, type ZitadelUser } from '@pta/portal-kit';
import { zitadelFromEnv } from './setup.ts';

async function main(): Promise<void> {
  const [who] = process.argv.slice(2);
  if (!who) throw new Error('usage: lost-phone.ts <e-mail address, or login name>');
  const z = zitadelFromEnv();
  const { result = [] } = await z.post<{ result?: ZitadelUser[] }>('/v2/users', {
    queries: [{ loginNameQuery: { loginName: who, method: 'TEXT_QUERY_METHOD_EQUALS_IGNORE_CASE' } }],
  });
  if (result.length !== 1) throw new Error(`no account signs in as ${who}`);
  // the same calls as the console's, as the setup account instead of its machine user
  const removed = await new ZitadelPeople(z as unknown as ZitadelApi, '').removeSecondFactors(result[0].userId);
  console.log(removed
    ? `The second factor of ${who} was removed, and the account is not locked. A new one is set up at the next sign-in.`
    : `${who} has no second factor, and the account is not locked.`);
}

main().catch((failure) => {
  console.error(String(failure));
  process.exit(1);
});
