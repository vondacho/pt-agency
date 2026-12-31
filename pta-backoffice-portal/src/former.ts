import type { Request, Response } from 'express';
import { rolesHere, type SignIn } from '@pta/portal-kit';
import { inBusiness, type Json, type Services } from './services.ts';

/** Whether a customer is nobody any more to the owner, or to the others. */
export const isNobody = (customer: Json | null | undefined, owner: boolean): boolean =>
  customer?.closing != null && (!owner || customer.closing.erased === true);

/** Who closed their account: only the owner still reads who they were, until that is erased, two years later. */
export class FormerClients {
  constructor(private readonly services: Services, private readonly signIn: SignIn) {}

  /** The ids of those hidden from who asks. */
  async ids(req: Request, res: Response): Promise<Set<string>> {
    const owner = await this.isOwner(req, res);
    return new Set((await this.services.customer.get<Json[]>('/customers', inBusiness(req))).filter((c) => isNobody(c, owner)).map((c) => c.id?.id));
  }

  isOwner(req: Request, res: Response): Promise<boolean> {
    return rolesHere(this.signIn, req, res).then((roles) => roles.has('owner'));
  }
}
