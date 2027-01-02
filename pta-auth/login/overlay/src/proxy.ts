import { buildCSP } from "@/lib/server/csp";
import { applyCustomHeaders } from "@/lib/server/custom-headers";
import { createLogger } from "@/lib/server/logger";
import { getServiceConfig } from "@/lib/server/service-url";
import { NextRequest, NextResponse } from "next/server";
import { FROM_COOKIE, FROM_HEADER, fromOf } from "./lib/pta/from";
import { INVITATION_COOKIE, invitationOf } from "./lib/pta/invitation";
import { REQUEST_ID_HEADER } from "./lib/pta/request-id";
import { getIframeOrigins } from "./lib/server/security-settings";

const logger = createLogger("middleware");

export const config = {
  matcher: ["/.well-known/:path*", "/oauth/:path*", "/oidc/:path*", "/idps/callback/:path*", "/saml/:path*", "/:path*"],
};

export async function proxy(request: NextRequest) {
  // Add the original URL as a header to all requests
  const requestHeaders = new Headers(request.headers);

  // Extract "organization" search param from the URL and set it as a header if available
  const organization = request.nextUrl.searchParams.get("organization");
  if (organization) {
    requestHeaders.set("x-zitadel-i18n-organization", organization);
  }

  // Operhythm: the sign-in's requestId for the layout, which draws the business's brand from it (see lib/pta/brand.ts),
  // and for who must have a second factor (lib/pta/second-factor.ts); a sign-in begins with it as authRequest
  const starting = request.nextUrl.pathname === "/login" ? request.nextUrl.searchParams.get("authRequest") : null;
  const requestId =
    request.nextUrl.searchParams.get("requestId") ?? (starting && !starting.startsWith("oidc_") ? `oidc_${starting}` : starting);
  requestHeaders.delete(REQUEST_ID_HEADER);
  if (requestId) {
    requestHeaders.set(REQUEST_ID_HEADER, requestId);
  }
  // who comes to see to their second factor: the portal they came from, until they are back there
  const arriving = request.nextUrl.pathname === "/second-factor" ? fromOf(request.nextUrl.searchParams) : undefined;
  const from = arriving ?? fromOf(request.cookies.get(FROM_COOKIE)?.value);
  requestHeaders.delete(FROM_HEADER);
  if (from && !requestId) {
    requestHeaders.set(FROM_HEADER, from);
  }

  // Internal infrastructure routes — skip middleware entirely.
  // /healthy and /ready are Kubernetes/Docker health probes that must respond
  // without depending on a ZITADEL backend.
  const skipPaths = ["/healthy", "/ready"];
  if (skipPaths.includes(request.nextUrl.pathname)) {
    return NextResponse.next({ request: { headers: requestHeaders } });
  }

  const { serviceConfig } = getServiceConfig(request.headers);
  const { baseUrl, publicHost, instanceHost } = serviceConfig;

  // Build CSP headers using security settings fetched directly from the
  // ZITADEL API (no self-loopback through the load balancer).
  const responseHeaders = new Headers();

  const cspFetchEnabled = process.env.CSP_FETCH_ENABLED !== "false";

  if (cspFetchEnabled) {
    try {
      const iframeOrigins = await getIframeOrigins(baseUrl, instanceHost, publicHost);

      responseHeaders.set("Content-Security-Policy", buildCSP({ serviceUrl: baseUrl, iframeOrigins }));

      if (!iframeOrigins) {
        responseHeaders.set("X-Frame-Options", "deny");
      }
    } catch (err) {
      logger.error("Failed to load security settings for CSP, using default CSP", {
        error: err instanceof Error ? err.message : String(err),
      });
      responseHeaders.set("Content-Security-Policy", buildCSP({ serviceUrl: baseUrl }));
      responseHeaders.set("X-Frame-Options", "deny");
    }
  } else {
    responseHeaders.set("Content-Security-Policy", buildCSP({ serviceUrl: baseUrl }));
    responseHeaders.set("X-Frame-Options", "deny");
  }

  // Only proxy paths need to be rewritten to the ZITADEL backend
  const proxyPaths = ["/.well-known/", "/oauth/", "/oidc/", "/idps/callback/", "/saml/", "/assets/"];
  const isMatched = proxyPaths.some((prefix) => request.nextUrl.pathname.startsWith(prefix));

  if (!isMatched) {
    const response = NextResponse.next({
      request: { headers: requestHeaders },
      headers: responseHeaders,
    });
    // Operhythm: an invitation's link names the portal it is for, until its password is chosen (see lib/pta/invitation.ts)
    if (request.nextUrl.pathname === "/verify" && request.nextUrl.searchParams.get("invite") === "true") {
      const invitation = invitationOf(request.nextUrl.searchParams);
      const path = request.nextUrl.basePath || "/";
      if (invitation) response.cookies.set(INVITATION_COOKIE, invitation, { path, maxAge: 3600, httpOnly: true, sameSite: "lax" });
      else response.cookies.set(INVITATION_COOKIE, "", { path, maxAge: 0 });
    }
    if (arriving) {
      response.cookies.set(FROM_COOKIE, arriving, { path: request.nextUrl.basePath || "/", maxAge: 1800, httpOnly: true, sameSite: "lax" });
    }
    return response;
  }

  // Proxy-specific headers
  if (publicHost) {
    requestHeaders.set("x-zitadel-public-host", publicHost);
  }
  if (instanceHost) {
    requestHeaders.set("x-zitadel-instance-host", instanceHost);
  }

  // Apply headers from CUSTOM_REQUEST_HEADERS environment variable
  applyCustomHeaders({
    set: (key, value) => requestHeaders.set(key, value),
    remove: (key) => requestHeaders.delete(key),
  });

  responseHeaders.set("Access-Control-Allow-Origin", "*");
  responseHeaders.set("Access-Control-Allow-Headers", "*");

  request.nextUrl.href = `${baseUrl}${request.nextUrl.pathname}${request.nextUrl.search}`;

  return NextResponse.rewrite(request.nextUrl, {
    request: {
      headers: requestHeaders,
    },
    headers: responseHeaders,
  });
}
