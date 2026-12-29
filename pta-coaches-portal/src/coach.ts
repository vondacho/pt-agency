import type { Request, Response } from 'express';
import {
  type BusinessPortal, Memberships, MEMBERSHIPS_CLAIM, problem, relayDetail, rolesHere, type Service, type SignIn, tenantOf,
} from '@pta/portal-kit';

export const COACH = 'coach';
const AGENDA_UNAVAILABLE = 'Your agenda is temporarily unavailable.';

/** A business the coach works for, by its slug and name. */
export interface CoachBusiness {
  id: string;
  name: string;
}

export interface Instructor {
  id: string;
  name: string;
}

/**
 * The signed-in coach: the businesses they coach for, and in each the instructor pta-booking has for their platform
 * account (the token's subject, the same in every business): each business says it by its own instructor naming the
 * account. The request's business comes first when they coach for it (its role, from the sign-in). Asked once per
 * request.
 */
export class Coach {
  private engagementsOnce?: Promise<Map<string, Instructor>>;
  private rolesOnce?: Promise<Set<string>>;

  constructor(
    private readonly req: Request,
    private readonly res: Response,
    private readonly signIn: SignIn,
    private readonly portal: BusinessPortal,
    private readonly booking: Service,
  ) {}

  /** The signed-in account's subject; 401 without one. */
  async account(): Promise<string> {
    const user = await this.signIn.user(this.req, this.res);
    if (!user?.sub) throw problem(401, 'Sign in first.');
    return user.sub;
  }

  /** The request's business. */
  here(): string {
    return tenantOf(this.req);
  }

  /** Whether they coach for the request's business (its role, from the sign-in). */
  async coachesHere(): Promise<boolean> {
    this.rolesOnce ??= rolesHere(this.signIn, this.req, this.res);
    return (await this.rolesOnce).has(COACH);
  }

  /** Where the coach is an instructor and still has the coach's role (their sign-in), by business: either may end. */
  private engagements(): Promise<Map<string, Instructor>> {
    this.engagementsOnce ??= (async () => {
      const user = await this.signIn.user(this.req, this.res);
      const byBusiness = new Map<string, Instructor>();
      if (!user?.sub) return byBusiness;
      const list = await this.booking.get<{ business: string; id: string; name: string }[]>('/platform/instructors',
        { query: { account: user.sub } }).catch((f) => { throw relayDetail(f, AGENDA_UNAVAILABLE); });
      const memberships = Memberships.of(user.claims[MEMBERSHIPS_CLAIM]);
      for (const e of list) if (memberships.roles(e.business).has(COACH) && !byBusiness.has(e.business)) byBusiness.set(e.business, { id: e.id, name: e.name });
      return byBusiness;
    })();
    return this.engagementsOnce;
  }

  /**
   * The slugs of the businesses the coach coaches for: the request's first when they coach for it (its role), then
   * every other business whose instructor names their account and which gives them that role.
   */
  async businesses(): Promise<string[]> {
    const found = await this.engagements();
    const here = this.here();
    const list: string[] = (await this.coachesHere()) ? [here] : [];
    for (const b of [...found.keys()].filter((b) => !list.includes(b) && b !== here).sort()) list.push(b);
    return list;
  }

  /** Whether the coach coaches for the business. */
  async coaches(business: string): Promise<boolean> {
    return (await this.businesses()).includes(business);
  }

  /** The business's name: the request's as registered, another's as pta-tenant tells (its slug if it cannot). */
  async business(id: string): Promise<CoachBusiness> {
    if (id === this.here()) {
      const registered = await this.portal.business(this.req);
      return { id, name: registered?.tenant.name ?? id };
    }
    try {
      return { id, name: (await this.portal.registry.tenant(id)).name };
    } catch {
      return { id, name: id };
    }
  }

  /** The instructor the coach is in this business; undefined when they do not work for it. */
  instructor(): Promise<Instructor | undefined> {
    return this.instructorIn(this.here());
  }

  /** The instructor the coach is in the business; undefined when pta-booking has none for their account there. */
  async instructorIn(business: string): Promise<Instructor | undefined> {
    return (await this.engagements()).get(business);
  }
}

const COACHES = new WeakMap<Request, Coach>();

/** The request's coach, made once. */
export function coachOf(req: Request, res: Response, signIn: SignIn, portal: BusinessPortal, booking: Service): Coach {
  let coach = COACHES.get(req);
  if (!coach) {
    coach = new Coach(req, res, signIn, portal, booking);
    COACHES.set(req, coach);
  }
  return coach;
}
