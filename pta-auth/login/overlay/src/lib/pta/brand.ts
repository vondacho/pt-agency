import "server-only";

import { createLogger } from "@/lib/server/logger";
import { getServiceConfig } from "@/lib/server/service-url";
import { getAuthRequest } from "@/lib/server/zitadel";
import { LRUCache } from "lru-cache";
import { ReadonlyHeaders } from "next/dist/server/web/spec-extension/adapters/headers";
import { FROM_HEADER } from "./from";
import { REQUEST_ID_HEADER } from "./request-id";

/** Operhythm: whose sign-in pages these are, from the host the sign-in goes back to (the auth request's redirect URI). */

const logger = createLogger("pta-brand");


export type Portal = "WWW" | "BACKOFFICE" | "WORKSPACE" | "CONSOLE";

/** The files of a business's brand, by what the pages ask for, in the order they are looked for (as its portals do). */
export const BRAND_FILES: Record<string, string[]> = {
  logo: ["logo.svg", "logo.png"],
  banner: ["banner-1", "banner"].flatMap((n) => ["jpg", "webp", "png", "svg"].map((ext) => `${n}.${ext}`)),
  "theme.css": ["theme.css"],
};

export interface Brand {
  /** the business's name, else the platform's */
  name: string;
  /** "Fabien Gérard" → FG; a leading acronym stays: "PT Agency" → PT */
  initials: string;
  /** the business (its slug); none: the platform's own pages */
  business?: string;
  /** the portal signing in; none when not known */
  portal?: Portal;
  /** where the brand and "back" lead: the customer site; none for a staff portal (its pages need signing in) */
  home?: string;
  /** a business made to be shown: its data and its accounts are invented */
  demo?: boolean;
  /** the business's languages; none: every language of the instance */
  languages?: string[];
  /** which of logo, banner, theme.css the business has */
  files: string[];
}

interface Tenant {
  id: string;
  hosts?: { host: string; portal: Portal }[];
  name?: string;
  demo?: boolean;
  brand?: { languages?: string[] };
}

const platformName = () => process.env.PTA_PLATFORM_NAME || "Operhythm";
const tenantUrl = () => (process.env.PTA_TENANT_URL || "http://localhost:8086").replace(/\/+$/, "");

/** Who asks pta-tenant, and the key that proves it (pta-common, CallerKeys); none in development. */
export function callerHeaders(): Record<string, string> {
  const key = process.env.PTA_CALLER_KEY?.trim();
  return key ? { "X-PTA-Caller": "pta-login", "X-PTA-Caller-Key": key } : {};
}

/** "8081=WWW,8085=BACKOFFICE": in development a host serves several portals, one per port */
function portalPorts(): Map<string, Portal> {
  const ports = new Map<string, Portal>();
  for (const entry of (process.env.PTA_PORTAL_PORTS || "").split(",")) {
    const [port, portal] = entry.split("=").map((s) => s.trim());
    if (port && portal) ports.set(port, portal.toUpperCase() as Portal);
  }
  return ports;
}

/** the origins of the platform's console (PTA_CONSOLE_ORIGINS, comma-separated) */
function consoleOrigins(): string[] {
  return (process.env.PTA_CONSOLE_ORIGINS || "").split(",").map((o) => o.trim().replace(/\/+$/, "")).filter(Boolean);
}

export function initialsOf(name: string): string {
  const words = name.split(/\s+/).filter(Boolean);
  if (words.length > 0 && /^[A-Z]{2,3}$/.test(words[0])) return words[0];
  return words.slice(0, 2).map((w) => w[0]!.toUpperCase()).join("");
}

async function tenantGet<T>(path: string): Promise<T | undefined> {
  const response = await fetch(tenantUrl() + path, { headers: { Accept: "application/json", ...callerHeaders() }, signal: AbortSignal.timeout(4000) });
  if (response.status === 404) return undefined;
  if (!response.ok) throw new Error(`pta-tenant answered ${response.status} for ${path}`);
  return (await response.json()) as T;
}

/** The business's brand files, by what the pages ask for (logo, banner, theme.css) → its file's name. */
export async function brandFiles(business: string): Promise<Map<string, string>> {
  const assets = (await tenantGet<{ name: string }[]>(`/tenants/${encodeURIComponent(business)}/assets`)) ?? [];
  const names = new Set(assets.map((a) => a.name));
  const files = new Map<string, string>();
  for (const [file, candidates] of Object.entries(BRAND_FILES)) {
    const found = candidates.find((c) => names.has(c));
    if (found) files.set(file, found);
  }
  return files;
}

/** in development, the port of a portal */
const portOf = (portal: Portal) => Array.from(portalPorts()).find(([, p]) => p === portal)?.[0];

function addressOf(tenant: Tenant | undefined, portal: Portal): string | undefined {
  const host = tenant?.hosts?.find((h) => h.portal === portal)?.host;
  if (!host) return undefined;
  // in development, http and the portal's port
  const port = portOf(portal);
  return port ? `http://${host}:${port}/` : `https://${host}/`;
}

/** Where a business's portal answers, from its first host; none: it has none. */
export async function portalAddress(business: string, portal: Portal): Promise<string | undefined> {
  return addressOf(await tenantGet<Tenant>(`/tenants/${encodeURIComponent(business)}`), portal);
}

/** Where the platform's console answers. */
export function consoleAddress(): string | undefined {
  const origin = consoleOrigins()[0];
  const port = portOf("CONSOLE");
  return origin ? `${origin}/` : port ? `http://localhost:${port}/` : undefined;
}

function platform(portal?: Portal): Brand {
  const name = platformName();
  return { name, initials: initialsOf(name), portal, files: [] };
}

async function brandOfTenant(tenant: Tenant, portal: Portal, home: string | undefined): Promise<Brand> {
  const name = tenant.name || platformName();
  const files = await brandFiles(tenant.id).catch(() => new Map<string, string>());
  return {
    name,
    initials: initialsOf(name),
    business: tenant.id,
    portal,
    home,
    demo: tenant.demo === true,
    languages: tenant.brand?.languages?.length ? tenant.brand.languages : undefined,
    files: Array.from(files.keys()),
  };
}

/** The brand of the pages coming back to this address (a portal's /login). */
export async function brandOf(redirectUri: string): Promise<Brand> {
  let url: URL;
  try {
    url = new URL(redirectUri);
  } catch {
    return platform();
  }
  if (consoleOrigins().includes(url.origin)) return platform("CONSOLE");
  const byPort = url.port ? portalPorts().get(url.port) : undefined;
  if (byPort === "CONSOLE") return platform("CONSOLE");
  // the business whose portal answers at the host: the one of its port, else whichever portal it is
  for (const portal of byPort ? [byPort] : (["WWW", "BACKOFFICE", "WORKSPACE"] as Portal[])) {
    const tenant = await tenantGet<Tenant>(`/tenants/by-host/${encodeURIComponent(url.hostname)}?portal=${portal}`);
    if (!tenant) continue;
    return brandOfTenant(tenant, portal, portal === "WWW" ? url.origin : undefined);
  }
  return platform(byPort);
}

const cache = new LRUCache<string, Brand>({ max: 1000, ttl: 60_000 });

/** Of who came from a portal to see to their second factor ("studio-nord.WWW", ".CONSOLE"; see from.ts). */
async function brandOfPortal(from: string): Promise<Brand> {
  const [business, portal] = from.split(".") as [string, Portal];
  if (!business) return platform(portal);
  const tenant = await tenantGet<Tenant>(`/tenants/${encodeURIComponent(business)}`);
  return tenant ? brandOfTenant(tenant, portal, portal === "WWW" ? addressOf(tenant, portal) : undefined) : platform();
}

/** The brand of the page's sign-in (its requestId), cached a minute; the platform's when it cannot be told. */
export async function brandOfRequest(headers: ReadonlyHeaders): Promise<Brand> {
  const requestId = headers.get(REQUEST_ID_HEADER) ?? "";
  const from = headers.get(FROM_HEADER) ?? "";
  const signingIn = requestId.startsWith("oidc_");
  if (!signingIn && !from) return platform();
  const key = signingIn ? requestId : `from ${from}`;
  const cached = cache.get(key);
  if (cached) return cached;
  try {
    let brand: Brand;
    if (signingIn) {
      const { serviceConfig } = getServiceConfig(headers);
      const { authRequest } = await getAuthRequest({ serviceConfig, authRequestId: requestId.substring("oidc_".length) });
      brand = authRequest?.redirectUri ? await brandOf(authRequest.redirectUri) : platform();
    } else {
      brand = await brandOfPortal(from);
    }
    cache.set(key, brand);
    return brand;
  } catch (error) {
    // a finished or unknown sign-in, or pta-tenant unavailable: the platform's pages
    logger.warn("brand not found", { requestId, error: error instanceof Error ? error.message : String(error) });
    return platform();
  }
}
