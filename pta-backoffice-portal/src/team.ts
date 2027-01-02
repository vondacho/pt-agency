import type { Request, RequestHandler, Router } from 'express';
import {
  bodyText, bodyUuid, type Business, type Grant, isPending, languagesOf, log, Problem, ServiceError, tenantOf,
  type SignIn, type ZitadelPeople, type ZitadelUser,
} from '@pta/portal-kit';
import { refused } from './refusals.ts';
import type { SecondFactors } from './second-factor.ts';
import { compare, inBusiness, type Json, type Services } from './services.ts';

/** The accounts at the identity provider and their roles, as far as the team needs them. */
export type People = Pick<ZitadelPeople, 'grants' | 'grantOf' | 'grant' | 'users' | 'userByEmail' | 'createUser' | 'hasPassword'
  | 'invite' | 'nameIn' | 'call' | 'forgetName' | 'removeSecondFactors' | 'accountsOf'>;

/** What an owner gives and takes here. Owners are the platform's operator's to name. */
const ROLES = ['coach', 'staff'] as const;
type Role = typeof ROLES[number];

/** An instructor as pta-booking has them, with their account when they may sign in. */
interface Instructor {
  id: string;
  name: string;
  account?: string | null;
}

/** The most people of a business who have not accepted yet: an invitation is an e-mail to anybody's address. */
const MOST_WAITING = 20;

/**
 * Who works for the business: the owner adds and removes its coaches and its staff. Their account and roles are at the
 * identity provider, the coaches' sessions at pta-booking. Only the roles {@code <this business>:coach} and
 * {@code <this business>:staff} are ever written: what someone is elsewhere, or as an owner, stays.
 *
 * What takes several steps may stop halfway: the owner is told, and doing it again finishes it without a duplicate.
 */
export function teamRoutes(
  api: Router, services: Services, ownerOnly: RequestHandler, people: People | undefined,
  business: (req: Request) => Promise<Business | undefined>, languages: { all: string[]; first: string },
  secondFactors: SecondFactors, signIn: SignIn,
): void {
  const { booking, customer } = services;
  const team = (): People => {
    if (!people) throw refused('TeamNotSetUp');
    return people;
  };
  const unavailable = (failure: unknown): never => {
    if (failure instanceof Problem) throw failure;
    log.warn(`the team could not be read: ${String(failure)}`);
    throw refused('TeamUnavailable');
  };
  /** A refusal stays one; anything else stopped the change halfway. */
  const halfway = (failure: unknown): never => {
    if (failure instanceof Problem) throw failure;
    const code = failure instanceof ServiceError ? failure.code() : undefined;
    if (code === 'AccountTaken' || code === 'InstructorHasAccount') throw refused(code);
    log.warn(`a change of the team stopped halfway: ${String(failure)}`);
    throw refused('NotFinished');
  };
  const instructorsOf = (req: Request) => booking.get<Instructor[]>('/instructors/accounts', inBusiness(req));

  /** One change at a time to a person's roles: they are written together, with those at the other businesses. */
  const changing = new Map<string, Promise<unknown>>();
  async function alone<T>(account: string, change: () => Promise<T>): Promise<T> {
    const before = changing.get(account) ?? Promise.resolve();
    const mine = before.catch(() => undefined).then(change);
    changing.set(account, mine);
    try {
      return await mine;
    } finally {
      if (changing.get(account) === mine) changing.delete(account);
    }
  }

  const rolesIn = (grant: Grant | undefined, slug: string) => (grant?.roleKeys ?? [])
    .filter((key) => key.startsWith(`${slug}:`)).map((key) => key.substring(slug.length + 1));

  /** Writes the person's roles of this business, the others left as they are at that moment. */
  async function write(slug: string, account: string, roles: readonly Role[]): Promise<void> {
    const grant = await team().grantOf(account);
    const others = (grant?.roleKeys ?? []).filter((key) => !ROLES.some((role) => key === `${slug}:${role}`));
    const keys = [...others, ...roles.map((role) => `${slug}:${role}`)];
    if ([...keys].sort().join() !== [...(grant?.roleKeys ?? [])].sort().join()) await team().grant(account, grant, keys);
  }

  /** Someone of this business: by their roles here, or as its instructor; 404 for anybody else. */
  async function member(req: Request) {
    const account = String(req.params.id);
    if (!/^[\w-]{1,200}$/.test(account)) throw refused('NotInTeam');
    const slug = tenantOf(req);
    const [grant, instructors] = await Promise.all([team().grantOf(account), instructorsOf(req)]).catch(unavailable);
    const roles = rolesIn(grant, slug);
    const instructor = instructors.find((i) => i.account === account);
    if (roles.length === 0 && !instructor) throw refused('NotInTeam');
    return { account, slug, roles, owner: roles.includes('owner'), instructor };
  }

  const fullName = (user: ZitadelUser | undefined) => `${user?.human?.profile?.givenName ?? ''} ${user?.human?.profile?.familyName ?? ''}`.trim();

  /**
   * Tells them: the identity provider's invitation to who has not chosen a password yet, else the business's own
   * e-mail. False when it did not leave; they are in the team all the same.
   */
  async function tell(req: Request, user: ZitadelUser, roles: readonly Role[]): Promise<boolean> {
    try {
      if (isPending(user)) {
        await team().invite(user.userId, tenantOf(req), portalOf(roles));
      } else {
        await customer.post('/team-welcomes', inBusiness(req, {
          body: { address: user.human?.email?.email, roles: roles.map((role) => role.toUpperCase()) },
        }));
      }
      return true;
    } catch (failure) {
      // never who
      log.warn(`someone was not told they are in the team: ${String(failure)}`);
      return false;
    }
  }

  api.use('/team', ownerOnly);

  /**
   * Everyone, with their roles here and whether they accepted; and the instructors who have no access.
   * {@code unfinished}: a change stopped halfway. The name is the one this business gave: who they are elsewhere is not
   * its to know.
   */
  api.get('/team', async (req, res) => {
    const slug = tenantOf(req);
    const [grants, instructors] = await Promise.all([team().grants(), instructorsOf(req)]).catch(unavailable);
    const roles = new Map(grants.map((g) => [g.userId, rolesIn(g, slug)] as const).filter(([, here]) => here.length > 0));
    const byAccount = new Map(instructors.filter((i) => i.account).map((i) => [i.account!, i]));
    const accounts = [...new Set([...roles.keys(), ...byAccount.keys()])];
    const [users, names] = await Promise.all([
      team().users(accounts), Promise.all(accounts.map((account) => team().nameIn(slug, account))),
    ]).catch(unavailable);
    const members = accounts.map((account, i) => {
      const user = users.find((u) => u.userId === account);
      const here = roles.get(account) ?? [];
      const instructor = byAccount.get(account);
      return {
        id: account,
        name: names[i] || instructor?.name || fullName(user) || user?.username || '?',
        address: user?.human?.email?.email ?? null,
        coach: here.includes('coach') || !!instructor,
        staff: here.includes('staff'),
        owner: here.includes('owner'),
        waiting: isPending(user),
        unfinished: here.includes('coach') !== !!instructor,
      };
    });
    res.json({
      members: members.sort((a, b) => compare(a.name, b.name)),
      withoutAccess: instructors.filter((i) => !i.account).map((i) => ({ id: i.id, name: i.name })).sort((a, b) => compare(a.name, b.name)),
    });
  });

  /**
   * Adds someone, with an account already or not: the answer does not tell which. {@code instructor}: an instructor
   * who had no access and whose sessions and ratings they keep.
   */
  api.post('/team', async (req, res) => {
    const slug = tenantOf(req);
    const people = team();
    const known = bodyUuid(req.body?.instructor);
    const roles = rolesOf(req.body?.roles);
    if (known && !roles.includes('coach')) throw refused('RoleMissing');
    const given = nameOf(req.body?.firstName);
    const family = nameOf(req.body?.lastName);
    const address = addressOf(req.body?.address);
    const here = await business(req).catch(unavailable);
    if (here?.tenant.demo) throw refused('DemoBusiness');

    const done = await alone(address, async () => {
      let user = await people.userByEmail(address).catch(unavailable);
      if (user) {
        // somebody registered it and never proved it is theirs: they may not be who the owner means
        if (isPending(user) && await people.hasPassword(user.userId).catch(unavailable)) throw refused('AccountUnconfirmed');
        if (rolesIn(await people.grantOf(user.userId).catch(unavailable), slug).length > 0) throw refused('AlreadyInTeam');
      } else {
        if (await waitingIn(slug).catch(unavailable) >= MOST_WAITING) throw refused('TooManyWaiting');
        const language = languagesOf(here, languages.all, languages.first).defaultLanguage;
        const userId = await people.createUser(address, given, family, language);
        user = { userId, state: 'USER_STATE_INITIAL', human: { email: { email: address } } };
      }
      const { userId } = user;
      return alone(userId, async () => {
        const name = `${given} ${family}`;
        await people.call(slug, userId, name);
        if (roles.includes('coach')) {
          await booking.post('/instructors', inBusiness(req, { body: { name, account: userId, ...(known ? { instructor: known } : {}) } }));
        }
        await write(slug, userId, roles);
        return { name, told: await tell(req, user, roles) };
      });
    }).catch(halfway);
    res.status(201).json(done);
  });

  async function waitingIn(slug: string): Promise<number> {
    const accounts = (await team().grants()).filter((g) => rolesIn(g, slug).length > 0).map((g) => g.userId);
    return (await team().users(accounts)).filter(isPending).length;
  }

  /** Their roles here, coach or staff or both; also finishes what stopped halfway. An owner may coach too. */
  api.put('/team/:id', async (req, res) => {
    const who = await member(req);
    const roles = who.owner && !rolesAsked(req.body?.roles).length ? [] : rolesOf(req.body?.roles);
    const { account, slug, instructor } = who;
    const [user] = await team().users([account]).catch(unavailable);
    if (!user) throw refused('NotInTeam');
    // an owner has the back office already: only whether they coach changes
    const kept = who.owner ? ROLES.filter((role) => role === 'coach' ? roles.includes(role) : who.roles.includes(role)) : roles;
    const done = await alone(account, async () => {
      let sessions = 0;
      if (kept.includes('coach')) {
        const name = instructor?.name || await team().nameIn(slug, account) || fullName(user);
        if (!instructor) await booking.post('/instructors', inBusiness(req, { body: { name, account } }));
      } else if (instructor) {
        sessions = await leave(req, instructor);
      }
      await write(slug, account, kept);
      // whose adding had stopped before they were told
      return { sessions, told: who.roles.length > 0 || await tell(req, user, kept) };
    }).catch(halfway);
    res.json(done);
  });

  async function leave(req: Request, instructor: Instructor): Promise<number> {
    return (await booking.post<Json>(`/instructors/${instructor.id}/departure`, inBusiness(req))).sessions ?? 0;
  }

  /** How many sessions to come would have nobody to lead them. */
  api.get('/team/:id/departure', async (req, res) => {
    const { instructor } = await member(req);
    const sessions = instructor
      ? (await booking.get<Json>(`/instructors/${instructor.id}/departure`, inBusiness(req)).catch(unavailable)).sessions : 0;
    res.json({ sessions });
  });

  /** They no longer work here; their account, and their work elsewhere, stay. */
  api.delete('/team/:id', async (req, res) => {
    const { account, slug, owner, instructor } = await member(req);
    if (owner) throw refused('OwnerStays');
    const sessions = await alone(account, async () => {
      const left = instructor ? await leave(req, instructor) : 0;
      await write(slug, account, []);
      await team().forgetName(slug, account);
      return left;
    }).catch(halfway);
    res.json({ sessions });
  });

  /** They lost their phone: their password is enough until they set up another second factor. */
  api.delete('/team/:id/second-factor', async (req, res) => {
    const { account, owner } = await member(req);
    if (owner) throw refused('OperatorOnly');
    res.json(await secondFactors.ofMember(req, (await signIn.user(req, res))?.sub, account));
  });

  /** The invitation once more, to who has not accepted yet; the link of before no longer works. */
  api.post('/team/:id/invitation', async (req, res) => {
    const { account, slug, roles } = await member(req);
    if (roles.length === 0) throw refused('NotFinished');
    if ((await business(req).catch(unavailable))?.tenant.demo) throw refused('DemoBusiness');
    const [user] = await team().users([account]).catch(unavailable);
    if (!isPending(user)) throw refused('NotWaiting');
    await team().invite(account, slug, portalOf(roles)).catch(unavailable);
    res.status(204).end();
  });
}

/** Where they work first: a coach who is nothing else has no back office. */
function portalOf(roles: readonly string[]): 'BACKOFFICE' | 'WORKSPACE' {
  return roles.some((role) => role !== 'coach') ? 'BACKOFFICE' : 'WORKSPACE';
}

function rolesAsked(value: unknown): Role[] {
  return Array.isArray(value) ? ROLES.filter((role) => value.includes(role)) : [];
}

function rolesOf(value: unknown): Role[] {
  const roles = rolesAsked(value);
  if (roles.length === 0) throw refused('RoleMissing');
  return roles;
}

/** A first or last name; no sign which makes a link or a tag of it: it goes into e-mails. */
function nameOf(value: unknown): string {
  const name = bodyText(value)?.replace(/\s+/g, ' ').trim() ?? '';
  if (!name || name.length > 100 || /[<>@/\\:]|\p{Cc}/u.test(name)) throw refused('NameInvalid');
  return name;
}

function addressOf(value: unknown): string {
  const address = bodyText(value)?.trim().toLowerCase() ?? '';
  if (address.length > 200 || !/^[^\s@<>",;:\\()]+@[^\s@<>",;:\\()]+\.[^\s@<>",;:\\().]{2,}$/.test(address)) throw refused('InvalidAddress');
  return address;
}
