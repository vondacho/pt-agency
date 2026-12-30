import { BRAND_FILES, brandFiles, callerHeaders } from "@/lib/pta/brand";
import { NextRequest } from "next/server";

const TYPES: Record<string, string> = {
  svg: "image/svg+xml",
  png: "image/png",
  jpg: "image/jpeg",
  webp: "image/webp",
  css: "text/css; charset=utf-8",
};
const SLUG = /^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$/;

/**
 * Operhythm: a business's brand file for its sign-in pages (logo, banner, theme.css), from pta-tenant, served here so
 * that the pages load nothing from another origin. 404 when it has none.
 */
export async function GET(_request: NextRequest, { params }: { params: Promise<{ slug: string; file: string }> }) {
  const { slug, file } = await params;
  if (!SLUG.test(slug) || !BRAND_FILES[file]) return new Response(null, { status: 404 });
  try {
    const name = (await brandFiles(slug)).get(file);
    if (!name) return new Response(null, { status: 404 });
    const tenantUrl = (process.env.PTA_TENANT_URL || "http://localhost:8086").replace(/\/+$/, "");
    const found = await fetch(`${tenantUrl}/tenants/${slug}/assets/${encodeURIComponent(name)}`, {
      headers: callerHeaders(),
      signal: AbortSignal.timeout(4000),
    });
    if (!found.ok) return new Response(null, { status: found.status === 404 ? 404 : 502 });
    return new Response(await found.arrayBuffer(), {
      headers: {
        "Content-Type": TYPES[name.substring(name.lastIndexOf(".") + 1)] ?? "application/octet-stream",
        "Cache-Control": "public, max-age=300",
        "X-Content-Type-Options": "nosniff",
        // an SVG is shown as a picture, never as a page
        "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; sandbox",
      },
    });
  } catch {
    return new Response(null, { status: 502 });
  }
}
