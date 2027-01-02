import type { Request } from 'express';
import { log, Problem, tenantOf, worksOnlyFor } from '@pta/portal-kit';
import { refused } from './refusals.ts';
import { inBusiness, type Services } from './services.ts';
import type { People } from './team.ts';

/**
 * Somebody lost the phone or the device their second factor is on: the owner, who knows them, lets them in again. Not an
 * owner, nor an operator, nor who works for another business too: their account opens more than this business, whose
 * owner must not weaken it. That is the operator's to do; the owner is not told why, since what someone does elsewhere
 * is not theirs to know.
 */
export class SecondFactors {
  constructor(
    private readonly services: Services,
    private readonly people: People | undefined,
  ) {}

  ofMember(req: Request, by: string | undefined, account: string): Promise<{ told: boolean }> {
    return this.reset(req, by, async () => [account]);
  }

  ofClient(req: Request, by: string | undefined, customer: string): Promise<{ told: boolean }> {
    return this.reset(req, by, (people) => people.accountsOf(tenantOf(req), customer));
  }

  /** {@code told}: whether the e-mail left; the second factor is gone all the same. */
  private async reset(req: Request, by: string | undefined, whose: (people: People) => Promise<string[]>): Promise<{ told: boolean }> {
    const { people } = this;
    if (!people) throw refused('TeamNotSetUp');
    try {
      const accounts = await whose(people);
      const grants = await Promise.all(accounts.map((account) => people.grantOf(account)));
      if (!grants.every((grant) => worksOnlyFor(tenantOf(req), grant))) throw refused('OperatorOnly');
      const reset: string[] = [];
      for (const account of accounts) if (await people.removeSecondFactors(account)) reset.push(account);
      if (reset.length === 0) throw refused('NoSecondFactor');
      log.info(`second factor of ${reset.join(', ')} removed by ${by}`);
      return { told: await this.tell(req, people, reset) };
    } catch (failure) {
      if (failure instanceof Problem) throw failure;
      log.warn(`a second factor was not removed: ${String(failure)}`);
      throw refused('AccountsUnavailable');
    }
  }

  private async tell(req: Request, people: People, accounts: string[]): Promise<boolean> {
    try {
      for (const { human } of await people.users(accounts)) {
        await this.services.customer.post('/second-factor-removals', inBusiness(req, {
          body: { address: human?.email?.email, language: human?.profile?.preferredLanguage },
        }));
      }
      return true;
    } catch (failure) {
      // never who
      log.warn(`someone was not told that their second factor was removed: ${String(failure)}`);
      return false;
    }
  }
}
