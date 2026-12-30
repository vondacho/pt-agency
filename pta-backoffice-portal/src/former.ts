import type { Request, Response } from 'express';
import { rolesHere, type SignIn } from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

/** Who closed their account: only the owner still reads who they were. */
export class FormerClients {
  constructor(private readonly services: Services, private readonly signIn: SignIn) {}

  /** Whether the client is nobody any more to who asks. */
  async hidden(req: Request, res: Response, customer: Json): Promise<boolean> {
    return customer.closing != null && !(await this.isOwner(req, res));
  }

  /** The ids of those hidden from who asks; none for the owner. */
  async ids(req: Request, res: Response): Promise<Set<string>> {
    if (await this.isOwner(req, res)) return new Set();
    return new Set((await this.services.customer.get<Json[]>('/customers', inBusiness(req))).filter((c) => c.closing != null).map((c) => c.id?.id));
  }

  isOwner(req: Request, res: Response): Promise<boolean> {
    return rolesHere(this.signIn, req, res).then((roles) => roles.has('owner'));
  }
}
