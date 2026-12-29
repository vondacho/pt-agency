import "server-only";

import { createLogger } from "@/lib/server/logger";
import { portalAddress, type Portal } from "./brand";

/**
 * PT Agency: where someone invited to work for a business goes once their password is chosen. The invitation's link
 * names the business and the portal; Zitadel's pages drop them on the way, a cookie keeps them (see proxy.ts).
 */

const logger = createLogger("pta-invitation");

export const INVITATION_COOKIE = "pta_invitation";

/** The page's cookie from the invitation's link: "studio-nord.BACKOFFICE"; none: the link names no portal of a business. */
export function invitationOf(params: URLSearchParams): string | undefined {
  const business = params.get("business") ?? "";
  const portal = params.get("portal") ?? "";
  return /^[a-z0-9-]{1,100}$/.test(business) && /^(BACKOFFICE|WORKSPACE)$/.test(portal) ? `${business}.${portal}` : undefined;
}

/** The portal they were invited to, at the address pta-tenant knows: a link made up by somebody leads nowhere else. */
export async function invitedTo(cookie: string | undefined): Promise<{ portal: Portal; address: string } | undefined> {
  const [business, portal] = (cookie ?? "").split(".");
  if (!invitationOf(new URLSearchParams({ business: business ?? "", portal: portal ?? "" }))) return undefined;
  try {
    const address = await portalAddress(business, portal as Portal);
    return address ? { portal: portal as Portal, address } : undefined;
  } catch (error) {
    // pta-tenant unavailable: they are signed in all the same
    logger.warn("portal not found", { business, error: error instanceof Error ? error.message : String(error) });
    return undefined;
  }
}
