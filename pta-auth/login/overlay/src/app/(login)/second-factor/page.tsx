import { Button, ButtonColors, ButtonVariants } from "@/components/button";
import { DynamicTheme } from "@/components/dynamic-theme";
import { brandOfRequest } from "@/lib/pta/brand";
import { FROM_HEADER } from "@/lib/pta/from";
import { asksForOne, factorsOf, justGiven, signedIn, wayBack } from "@/lib/pta/second-factor";
import { removeMine } from "@/lib/actions/pta-second-factor";
import { getServiceConfig } from "@/lib/server/service-url";
import { loadMostRecentSession } from "@/lib/server/session";
import { getBrandingSettings } from "@/lib/server/zitadel";
import type { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { headers } from "next/headers";
import Link from "next/link";
import { redirect } from "next/navigation";

export const dynamic = "force-dynamic";

export async function generateMetadata(): Promise<Metadata> {
  return { title: (await getTranslations("pta"))("secondFactor.title") };
}

/**
 * Operhythm: one's own second factor: what one has, one more, one less. Opened from each portal, which its parameters
 * name (?business=…&portal=…). Who is not signed in, or has not just given theirs, does so first, on Zitadel's pages,
 * and comes back (signedin/page.tsx).
 */
export default async function Page(props: { searchParams: Promise<Record<string, string | undefined>> }) {
  const { remove, done } = await props.searchParams;
  const _headers = await headers();
  const { serviceConfig } = getServiceConfig(_headers);

  const session = await loadMostRecentSession({ serviceConfig, sessionParams: {} });
  if (!signedIn(session)) redirect("/loginname");
  const user = session.factors!.user!;
  const factors = await factorsOf(serviceConfig, user.id);
  const as = new URLSearchParams({ loginName: user.loginName });
  if (!justGiven(session, factors)) {
    const kinds = new Set(factors.map((f) => f.kind));
    redirect(`${kinds.size > 1 ? "/mfa" : kinds.has("app") ? "/otp/time-based" : "/u2f"}?${as}`);
  }

  const [t, branding, brand, back] = await Promise.all([
    getTranslations("pta"),
    getBrandingSettings({ serviceConfig }),
    brandOfRequest(_headers),
    wayBack(_headers.get(FROM_HEADER) ?? undefined),
  ]);
  const going = factors.find((f) => f.id === remove);
  const nameOf = (f: (typeof factors)[number]) => (f.kind === "app" ? t("secondFactor.app") : (f.name ?? t("secondFactor.device")));
  // setting one up ends with giving it once: then it is known to work, and the page opens again
  as.set("checkAfter", "true");

  return (
    <DynamicTheme branding={branding}>
      <div className="flex flex-col space-y-4">
        <h1>{t(going ? "secondFactor.removeTitle" : "secondFactor.title")}</h1>
        <p className="ztdl-p">
          {going ? t("secondFactor.removeWhich", { name: nameOf(going) }) : t("secondFactor.what")}
        </p>
      </div>

      {going ? (
        <form action={removeMine} className="pta-factors">
          <input type="hidden" name="session" value={session.id} />
          <input type="hidden" name="factor" value={going.id} />
          {factors.length === 1 && (
            <p className="pta-note">{t(asksForOne(brand) ? "secondFactor.lastAsked" : "secondFactor.last")}</p>
          )}
          <div className="pta-actions">
            <Link href="/second-factor">{t("secondFactor.keep")}</Link>
            <Button type="submit" variant={ButtonVariants.Primary} color={ButtonColors.Warn} data-testid="remove-button">
              {t("secondFactor.remove")}
            </Button>
          </div>
        </form>
      ) : (
        <div className="pta-factors">
          <p className="pta-account">{user.loginName}</p>
          {done === "removed" && (
            <p className="pta-note" role="status">
              {t("secondFactor.removed")}
            </p>
          )}
          {factors.length === 0 ? (
            <p className="pta-none">{t("secondFactor.none")}</p>
          ) : (
            <ul>
              {factors.map((f) => (
                <li key={f.id} data-factor={f.kind}>
                  <span>{nameOf(f)}</span>
                  <Link href={`/second-factor?${new URLSearchParams({ remove: f.id })}`}>{t("secondFactor.remove")}</Link>
                </li>
              ))}
            </ul>
          )}
          {factors.length === 1 && <p className="pta-note">{t("secondFactor.another")}</p>}
          <h2>{t("secondFactor.add")}</h2>
          {!factors.some((f) => f.kind === "app") && (
            <Link className="pta-add" href={`/otp/time-based/set?${as}`}>
              <strong>{t("secondFactor.app")}</strong>
              <span>{t("secondFactor.appHow")}</span>
            </Link>
          )}
          <Link className="pta-add" href={`/u2f/set?${as}`}>
            <strong>{t("secondFactor.device")}</strong>
            <span>{t("secondFactor.deviceHow")}</span>
          </Link>
          {back && (
            <p className="back">
              {/* another site: no client navigation */}
              <a href={back}>{t(brand.portal === "WWW" ? "backToSite" : "secondFactor.back")}</a>
            </p>
          )}
        </div>
      )}
    </DynamicTheme>
  );
}
