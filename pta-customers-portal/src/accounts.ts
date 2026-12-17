import { metadataValue, seg, ZitadelApi } from '@pta/portal-kit';
import { participantKey } from './participant.ts';

export interface Account {
  userId: string;
  username?: string;
}

/**
 * The accounts at the identity provider (Zitadel's API), as far as the site needs them: linking an account to its
 * participant in a business (the metadata {@code customers.<business>} = the customer's id, which only the platform may
 * set). The site acts as the machine user {@code pta-registration}, an ORG_USER_MANAGER of the platform's organization.
 */
export class ZitadelAccounts {
  private readonly zitadel: ZitadelApi;

  constructor(url: string, clientId: string, clientSecret: string) {
    this.zitadel = new ZitadelApi(url, clientId, clientSecret, 7000);
  }

  /** The accounts already linked to that participant of the business. */
  async linkedTo(business: string, customer: string): Promise<Account[]> {
    const found = await this.zitadel.post<{ result?: Account[] }>('/v2/users', {
      queries: [{
        andQuery: {
          queries: [
            { metadataKeyFilter: { key: participantKey(business), method: 'TEXT_FILTER_METHOD_EQUALS' } },
            { metadataValueFilter: { value: metadataValue(customer), method: 'BYTE_FILTER_METHOD_EQUALS' } },
          ],
        },
      }],
    });
    return found.result ?? [];
  }

  /** Links the account to the participant of the business, replacing its link there; the other businesses' kept. */
  async link(business: string, account: string, customer: string): Promise<void> {
    await this.zitadel.post(`/management/v1/users/${seg(account)}/metadata/${seg(participantKey(business))}`,
      { value: metadataValue(customer) });
  }
}
