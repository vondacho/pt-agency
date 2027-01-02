import type { Grant, ZitadelUser } from '@pta/portal-kit';
import type { SignInService } from '../../src/businesses.ts';
import type { App, OidcConfig } from '../../src/zitadel.ts';

const FABIEN = 'fabien-gerard';
const ROLES = ['owner', 'staff', 'coach'];

interface Account {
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
}

const account = (first: string, last: string, roles: string[], confirmed = true): Account => ({
  address: `${first.toLowerCase()}@example.ch`, first, last, password: true, confirmed, roles, invited: 0,
});

/** The identity provider, as far as the console needs it: the businesses' roles, the portals' apps, who has an account. An account's id is its address. */
export class Accounts implements SignInService {
  private everyone: Account[] = [];
  private keys: string[] = [];
  private portals: App[] = [];
  private answering = true;
  private mailing = true;

  constructor() {
    this.forget();
  }

  /** The scenario is over: everything is as before. */
  forget(): void {
    this.answering = true;
    this.mailing = true;
    this.keys = [FABIEN, 'lucia-nunez'].flatMap((business) => ROLES.map((role) => `${business}:${role}`));
    this.portals = ['pta-www', 'pta-backoffice', 'pta-workspace'].map((name) => ({ id: name, name, oidcConfig: {} }));
    this.everyone = [
      account('Olga', 'Meier', ['operator']),
      account('Fabien', 'Gérard', [`${FABIEN}:owner`]),
      account('Dana', 'Weber', [`${FABIEN}:staff`, 'lucia-nunez:staff']),
      account('Marco', 'Rossi', [`${FABIEN}:coach`]),
      account('Lucia', 'Núñez', ['lucia-nunez:owner', 'lucia-nunez:coach']),
      account('Eve', 'Moser', [], false),
    ];
  }

  answers(yes: boolean): void {
    this.answering = yes;
  }

  mailsLeave(yes: boolean): void {
    this.mailing = yes;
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

  async roles(): Promise<string[]> {
    this.check();
    return [...this.keys];
  }

  async addRoles(keys: string[]): Promise<void> {
    this.check();
    this.keys.push(...keys);
  }

  async apps(): Promise<App[]> {
    this.check();
    return this.portals;
  }

  async updateApp(app: App, changes: OidcConfig): Promise<void> {
    app.oidcConfig = { ...app.oidcConfig, ...changes };
  }

  async grants(): Promise<Grant[]> {
    this.check();
    return this.everyone.filter((a) => a.roles.length > 0).map((a) => ({ id: a.address, userId: a.address, roleKeys: [...a.roles] }));
  }

  async grantOf(userId: string): Promise<Grant | undefined> {
    return (await this.grants()).find((g) => g.userId === userId);
  }

  async grant(userId: string, _existing: Grant | undefined, roleKeys: string[]): Promise<void> {
    this.check();
    this.of(userId).roles = roleKeys;
  }

  async users(ids: string[]): Promise<ZitadelUser[]> {
    this.check();
    return this.everyone.filter((a) => ids.includes(a.address)).map((a) => ({
      userId: a.address, username: a.address, state: 'USER_STATE_ACTIVE',
      human: { profile: { givenName: a.first, familyName: a.last }, email: { email: a.address, isVerified: a.confirmed } },
    }));
  }

  async userByEmail(email: string): Promise<ZitadelUser | undefined> {
    return (await this.users([email]))[0];
  }

  async createUser(address: string, first: string, last: string): Promise<string> {
    this.check();
    this.everyone.push({ address, first, last, password: false, confirmed: false, roles: [], invited: 0 });
    return address;
  }

  async hasPassword(userId: string): Promise<boolean> {
    return this.of(userId).password;
  }

  async invite(userId: string): Promise<void> {
    if (!this.mailing) throw new Error('the mail server does not answer');
    this.of(userId).invited++;
  }

  async removeSecondFactors(userId: string): Promise<boolean> {
    this.check();
    const any = !!this.of(userId).factor;
    this.of(userId).factor = false;
    return any;
  }

  private check(): void {
    if (!this.answering) throw new Error('the identity provider does not answer');
  }
}
