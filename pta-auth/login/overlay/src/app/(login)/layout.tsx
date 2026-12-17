import "@/styles/globals.scss";
import "@/styles/pta.css";

import { LanguageProvider } from "@/components/language-provider";
import { PtaLanguages } from "@/components/pta-languages";
import { ThemeProvider } from "@/components/theme-provider";
import { LANGS } from "@/lib/i18n";
import { brandOfRequest, type Brand } from "@/lib/pta/brand";
import { getServiceConfig } from "@/lib/server/service-url";
import { getAllowedLanguages } from "@/lib/server/zitadel";
import * as Tooltip from "@radix-ui/react-tooltip";
import type { Metadata } from "next";
import { getLocale, getTranslations } from "next-intl/server";
import { headers } from "next/headers";
import React, { CSSProperties } from "react";

const basePath = process.env.NEXT_PUBLIC_BASE_PATH ?? "";

/** the portal signing in, named under the brand (none for the customers' site) */
const PORTAL_KEYS: Record<string, string> = { BACKOFFICE: "portalOffice", WORKSPACE: "portalCoach", CONSOLE: "portalAdmin" };

export async function generateMetadata(): Promise<Metadata> {
  const t = await getTranslations("pta");
  const brand = await brandOfRequest(await headers());
  const portal = brand.portal && PORTAL_KEYS[brand.portal] ? ` · ${t(PORTAL_KEYS[brand.portal])}` : "";
  return {
    title: t("pageTitle", { brand: brand.name }) + portal,
    robots: { index: false, follow: false },
    icons: brand.business ? undefined : { icon: `${basePath}/favicon.ico` },
  };
}

/**
 * PT Agency: the frame of the sign-in pages, as on the business's portals: its header (banner, logo or initials, name,
 * the portal), the page's panel, a footer with its languages. The business is the one whose portal the sign-in goes
 * back to; else the platform's.
 */
export default async function RootLayout({ children }: { children: React.ReactNode }) {
  const _headers = await headers();
  const { serviceConfig } = getServiceConfig(_headers);
  const brand: Brand = await brandOfRequest(_headers);
  const t = await getTranslations("pta");
  const locale = await getLocale();

  let languages = LANGS.map((l) => l.code);
  try {
    const settings = await getAllowedLanguages({ serviceConfig });
    if (settings.allowedLanguages?.length) languages = languages.filter((l) => settings.allowedLanguages.includes(l));
  } catch (e) {
    console.error("Failed to load supported languages", e);
  }
  // the business's languages only, when it has its own
  if (brand.languages) languages = languages.filter((l) => brand.languages!.includes(l));

  const files = (file: string) => (brand.business && brand.files.includes(file) ? `${basePath}/brand/${brand.business}/${file}` : undefined);
  const logo = files("logo");
  const banner = files("banner");
  const theme = files("theme.css");
  const portal = brand.portal && PORTAL_KEYS[brand.portal] ? t(PORTAL_KEYS[brand.portal]) : undefined;

  const brandContent = (
    <>
      {logo ? (
        // eslint-disable-next-line @next/next/no-img-element
        <img className="logo is-image" src={logo} alt="" aria-hidden="true" />
      ) : (
        <span className="logo" aria-hidden="true">
          {brand.initials}
        </span>
      )}
      <span className="brand-name">
        {brand.name}
        {portal && <span className="sub"> {portal}</span>}
      </span>
    </>
  );

  return (
    <html lang={locale} suppressHydrationWarning>
      <head>{theme && <link rel="stylesheet" href={theme} />}</head>
      <body className="pta">
        <ThemeProvider>
          <Tooltip.Provider>
            <LanguageProvider>
              <div className="canvas">
                <header
                  className={`site-header${banner ? " has-banner" : ""}`}
                  style={banner ? ({ "--pta-banner": `url('${banner}')` } as CSSProperties) : undefined}
                >
                  <div className="bar container">
                    {brand.home ? (
                      <a className="brand" href={brand.home}>
                        {brandContent}
                      </a>
                    ) : (
                      <span className="brand">{brandContent}</span>
                    )}
                  </div>
                </header>
                <main className="content">{children}</main>
                <footer className="site-footer">
                  <div className="container">
                    <span>
                      © {brand.name}
                      {portal && ` · ${portal}`}
                    </span>
                    <PtaLanguages languages={languages} label={t("language")} />
                  </div>
                </footer>
              </div>
            </LanguageProvider>
          </Tooltip.Provider>
        </ThemeProvider>
      </body>
    </html>
  );
}
