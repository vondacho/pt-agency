import type { Grant, ZitadelUser } from '@pta/portal-kit';
import type { People } from '../../src/team.ts';

const id = (end: string) => `c0000000-0000-0000-0000-0000000000${end}`;
const FABIEN = 'fabien-gerard';
export const LUCIA = id('03');

interface Account {
  id: string;
  address: string;
  first: string;
  last: string;
  /** has chosen a password */
  password: boolean;
  /** the address is theirs, proven */
  confirmed: boolean;
  roles: string[];
  invited: number;
  /** has an app, or a device */
  factor?: boolean;
  /** gave ten wrong codes */
  locked?: boolean;
  /** the portal the last invitation leads to: its business, its name */
  leadsTo?: string;
}

const account = (end: string, address: string, first: string, last: string, roles: string[], confirmed = true): Account =>
  ({ id: id(end), address: `${address}@example.ch`, first, last, password: true, confirmed, roles, invited: 0 });

/** The accounts' ids as the services' examples know them. */
const NEW: Record<string, string> = { 'nina@example.ch': id('09'), 'tom@example.ch': id('08'), 'sam@example.ch': id('10') };

/** The identity provider, as far as the team needs it: who has an account, and what they are where. */
export class Accounts implements People {
  private everyone: Account[] = [];
  private names = new Map<string, string>();
  /** the accounts of the clients who made one, by the client */
  private clients = new Map<string, string>();
  private answering = true;

  constructor() {
    this.forget();
  }

  /** The scenario is over: everything is as before. */
  forget(): void {
    this.answering = true;
    this.names.clear();
    this.clients = new Map([['20000000-0000-0000-0000-00000000000a', id('20')]]);
    this.everyone = [
      account('11', 'fabien', 'Fabien', 'Gérard', [`${FABIEN}:owner`]),
      account('12', 'dana', 'Dana', 'Weber', [`${FABIEN}:staff`, 'lucia-nunez:staff']),
      account('01', 'lea', 'Léa', 'Dubois', [`${FABIEN}:coach`, 'lucia-nunez:coach']),
      account('02', 'marco', 'Marco', 'Rossi', [`${FABIEN}:coach`]),
      account('07', 'sofia', 'Sofia', 'Weber', [`${FABIEN}:coach`]),
      account('03', 'lucia', 'Lucia', 'Núñez', ['lucia-nunez:owner', 'lucia-nunez:coach']),
      account('13', 'eve', 'Eve', 'Moser', [], false),
      account('20', 'alice', 'Alice', 'Martin', []),
    ];
  }

  answers(yes: boolean): void {
    this.answering = yes;
  }

  of(address: string): Account {
    const found = this.everyone.find((a) => a.address === address);
    if (!found) throw new Error(`${address} has no account`);
    return found;
  }

  /** What this person's sign-in says they are. */
  rolesOf(first: string): string[] {
    return this.everyone.find((a) => a.first === first)?.roles ?? [];
  }

  async grants(): Promise<Grant[]> {
    this.check();
    return this.everyone.filter((a) => a.roles.length > 0).map((a) => ({ id: a.id, userId: a.id, roleKeys: [...a.roles] }));
  }

  async grantOf(userId: string): Promise<Grant | undefined> {
    return (await this.grants()).find((g) => g.userId === userId);
  }

  async grant(userId: string, _existing: Grant | undefined, roleKeys: string[]): Promise<void> {
    this.everyone.find((a) => a.id === userId)!.roles = roleKeys;
  }

  async users(ids: string[]): Promise<ZitadelUser[]> {
    return this.everyone.filter((a) => ids.includes(a.id)).map((a) => ({
      userId: a.id, username: a.address, state: 'USER_STATE_ACTIVE',
      human: { profile: { givenName: a.first, familyName: a.last }, email: { email: a.address, isVerified: a.confirmed } },
    }));
  }

  async userByEmail(email: string): Promise<ZitadelUser | undefined> {
    this.check();
    const found = this.everyone.find((a) => a.address === email);
    return found && (await this.users([found.id]))[0];
  }

  async createUser(address: string, first: string, last: string): Promise<string> {
    if (!NEW[address]) throw new Error(`nobody plays ${address}`);
    this.everyone.push({ id: NEW[address], address, first, last, password: false, confirmed: false, roles: [], invited: 0 });
    return NEW[address];
  }

  async hasPassword(userId: string): Promise<boolean> {
    return this.everyone.some((a) => a.id === userId && a.password);
  }

  async invite(userId: string, business: string, portal: string): Promise<void> {
    const invited = this.everyone.find((a) => a.id === userId)!;
    invited.invited++;
    invited.leadsTo = `${business} ${portal}`;
  }

  async nameIn(business: string, userId: string): Promise<string | undefined> {
    return this.names.get(`${business}:${userId}`);
  }

  async call(business: string, userId: string, name: string): Promise<void> {
    this.names.set(`${business}:${userId}`, name);
  }

  async forgetName(business: string, userId: string): Promise<void> {
    this.names.delete(`${business}:${userId}`);
  }

  async removeSecondFactors(userId: string): Promise<boolean> {
    this.check();
    const theirs = this.everyone.find((a) => a.id === userId)!;
    const any = !!theirs.factor || !!theirs.locked;
    theirs.factor = theirs.locked = false;
    return any;
  }

  async accountsOf(_business: string, client: string): Promise<string[]> {
    this.check();
    return [this.clients.get(client)].filter((one) => one !== undefined);
  }

  /** Nora, a client, works for another business. */
  noraWorksElsewhere(): void {
    this.everyone.push({ ...account('21', 'nora', 'Nora', 'Fischer', ['lucia-nunez:staff']), factor: true });
    this.clients.set('20000000-0000-0000-0000-000000000001', id('21'));
  }

  private check(): void {
    if (!this.answering) throw new Error('the identity provider does not answer');
  }
}
