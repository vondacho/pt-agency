import "server-only";

import { createLogger } from "@/lib/server/logger";
import { hasVerifiedPrimaryFactor } from "@/lib/server/session";
import { createServiceForHost } from "@/lib/server/service";
import { type ServiceConfig } from "@/lib/server/zitadel";
import { Client, timestampDate } from "@zitadel/client";
import { Session } from "@zitadel/proto/zitadel/session/v2/session_pb";
import { LoginSettings } from "@zitadel/proto/zitadel/settings/v2/login_settings_pb";
import { AuthFactorState } from "@zitadel/proto/zitadel/user/v2/user_pb";
import { UserService } from "@zitadel/proto/zitadel/user/v2/user_service_pb";
import { headers } from "next/headers";
import { type Brand, brandOfRequest, consoleAddress, type Portal, portalAddress } from "./brand";
import { fromOf } from "./from";

/** Operhythm: who must have a second factor, and the page where one sees to one's own. */

const logger = createLogger("pta-second-factor");

/** The portals which ask whoever signs in for a second factor (PTA_MFA_PORTALS, comma-separated); none: nobody must. */
function askingPortals(): string[] {
  return (process.env.PTA_MFA_PORTALS || "").split(",").map((p) => p.trim().toUpperCase()).filter(Boolean);
}

/** Whether this portal asks for one. Not a business made to be shown: its accounts are there to be lent. */
export function asksForOne(brand: Brand): boolean {
  return !!brand.portal && !brand.demo && askingPortals().includes(brand.portal);
}

/**
 * Zitadel's login settings, for the portal signing in. Its own setting is for every account or none; its pages read it
 * here (patches/login-settings.patch), so that they set one up, ask for it and refuse "Skip" as they do by themselves.
 * Whoever has one is asked for it everywhere, this or not. The portals check what the sign-in says again, by themselves.
 */
export async function forThePortal(settings: LoginSettings | undefined): Promise<LoginSettings | undefined> {
  if (!settings || settings.forceMfa || askingPortals().length === 0) return settings;
  return asksForOne(await brandOfRequest(await headers())) ? { ...settings, forceMfa: true } : settings;
}

// --- the page

/** Back to that portal, at the address pta-tenant knows: a link made up by somebody leads nowhere else. */
export async function wayBack(from: string | undefined): Promise<string | undefined> {
  const [business, portal] = (fromOf(from) ?? "").split(".");
  if (!portal) return undefined;
  if (portal === "CONSOLE") return consoleAddress();
  return portalAddress(business, portal as Portal).catch((error) => {
    // pta-tenant unavailable: the page does without
    logger.warn("portal not found", { business, error: error instanceof Error ? error.message : String(error) });
    return undefined;
  });
}

/** One of theirs: the app (one at most), or a device by the name it was given when it was added. */
export interface Factor {
  id: string;
  kind: "app" | "device";
  name?: string;
}

export const APP = "app";

const users = (serviceConfig: ServiceConfig): Promise<Client<typeof UserService>> => createServiceForHost(UserService, serviceConfig);

export async function factorsOf(serviceConfig: ServiceConfig, userId: string): Promise<Factor[]> {
  const { result } = await (await users(serviceConfig)).listAuthenticationFactors({ userId });
  return result
    .filter((f) => f.state === AuthFactorState.READY)
    .flatMap((f): Factor[] => {
      if (f.type.case === "otp") return [{ id: APP, kind: "app" }];
      if (f.type.case === "u2f") return [{ id: f.type.value.id, kind: "device", name: f.type.value.name.trim() || undefined }];
      return [];
    });
}

export async function remove(serviceConfig: ServiceConfig, userId: string, factor: Factor): Promise<void> {
  const service = await users(serviceConfig);
  if (factor.kind === "app") await service.removeTOTP({ userId });
  else await service.removeU2F({ userId, u2fId: factor.id });
}

/** How long after giving their second factor they may change it: a computer left open is not enough. */
const FRESH = 10 * 60_000;

export const signedIn = (session: Session | undefined): session is Session =>
  !!session?.factors?.user?.id && hasVerifiedPrimaryFactor(session).valid;

/** Whether they gave one of theirs a moment ago; always, when they have none. */
export function justGiven(session: Session, factors: Factor[]): boolean {
  const given = [
    factors.some((f) => f.kind === "app") && session.factors?.totp?.verifiedAt,
    factors.some((f) => f.kind === "device") && session.factors?.webAuthN?.verifiedAt,
  ];
  return factors.length === 0 || given.some((at) => at && Date.now() - timestampDate(at).getTime() < FRESH);
}
