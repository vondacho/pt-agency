/**
 * Operhythm: the portal someone came from to see to their second factor, kept while they go through Zitadel's pages,
 * which know nothing of it (see proxy.ts): "studio-nord.WWW", ".CONSOLE".
 */
export const FROM_COOKIE = "pta_second_factor";

/** the same, for the layout and the pages */
export const FROM_HEADER = "x-pta-from";

const PORTALS = ["WWW", "BACKOFFICE", "WORKSPACE", "CONSOLE"];

/** From the page's parameters (business, portal) or the cookie; none: it names no portal. */
export function fromOf(source: URLSearchParams | string | undefined): string | undefined {
  const from = typeof source === "string" ? source : source ? `${source.get("business") ?? ""}.${source.get("portal") ?? ""}` : "";
  const [business, portal, more] = from.split(".");
  if (more !== undefined || !PORTALS.includes(portal)) return undefined;
  return portal === "CONSOLE" ? ".CONSOLE" : /^[a-z0-9-]{1,100}$/.test(business) ? from : undefined;
}
