import { DynamicTheme } from "@/components/dynamic-theme";
import { PtaSignInForm } from "@/components/pta-signin-form";
import { brandOfRequest } from "@/lib/pta/brand";
import { getServiceConfig } from "@/lib/server/service-url";
import { getDefaultOrg, getLoginSettings } from "@/lib/server/zitadel";
import { Organization } from "@zitadel/proto/zitadel/org/v2/org_pb";
import { Metadata } from "next";
import { getTranslations } from "next-intl/server";
import { headers } from "next/headers";
import Link from "next/link";

/** a staff portal's own words (only customers sign up) */
const STAFF: Record<string, string> = { BACKOFFICE: "Office", WORKSPACE: "Coach", CONSOLE: "Admin" };

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pta");
  const brand = await brandOfRequest(await headers());
  return { title: t("pageTitle", { brand: brand.name }) };
}

/**
 * PT Agency: the sign-in page: e-mail and password at once, in the business's words; a customer site offers to create
 * an account, and leads back to the site.
 */
export default async function Page(props: { searchParams: Promise<Record<string | number | symbol, string | undefined>> }) {
  const searchParams = await props.searchParams;
  const loginName = searchParams?.loginName;
  const requestId = searchParams?.requestId;
  const organization = searchParams?.organization;

  const _headers = await headers();
  const { serviceConfig } = getServiceConfig(_headers);
  const t = await getTranslations("pta");
  const brand = await brandOfRequest(_headers);
  const staff = brand.portal ? STAFF[brand.portal] : undefined;

  let defaultOrganization;
  if (!organization) {
    const org: Organization | null = await getDefaultOrg({ serviceConfig });
    if (org) defaultOrganization = org.id;
  }
  const loginSettings = await getLoginSettings({ serviceConfig, organization: organization ?? defaultOrganization });

  const registerParams = new URLSearchParams();
  if (organization) registerParams.append("organization", organization);
  if (requestId) registerParams.append("requestId", requestId);

  return (
    <DynamicTheme>
      <div>
        <h1>{staff ? t(`signIn${staff}`) : t("signInTo", { brand: brand.name })}</h1>
      </div>

      <div className="w-full">
        {loginSettings?.allowLocalAuthentication && (
          <PtaSignInForm
            loginName={loginName}
            requestId={requestId}
            organization={organization}
            defaultOrganization={defaultOrganization}
            allowPasswordReset={!loginSettings?.hidePasswordReset}
          />
        )}
        {loginSettings?.allowRegister && !staff && (
          <p className="signup">
            {t("newHere", { brand: brand.name })} <Link href={`/register?${registerParams}`}>{t("createAccount")}</Link>
          </p>
        )}
        {brand.home && (
          <p className="back">
            <a href={brand.home}>{t("backToSite")}</a>
          </p>
        )}
      </div>
    </DynamicTheme>
  );
}
