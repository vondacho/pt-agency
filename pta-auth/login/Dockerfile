# pta-login: the sign-in pages of Operhythm, Zitadel's Login V2 with our files over its own (overlay/; see README.md).
# Built from Zitadel's sources at ZITADEL_VERSION (the same as the Zitadel server's), which this file fetches.
ARG ZITADEL_VERSION=v4.22.1

FROM node:24-alpine AS build
ARG ZITADEL_VERSION
RUN apk add --no-cache git
WORKDIR /src
RUN git clone --quiet --depth 1 --branch "$ZITADEL_VERSION" --filter=blob:none --sparse https://github.com/zitadel/zitadel.git . \
 && git sparse-checkout set apps/login packages proto
ENV COREPACK_ENABLE_DOWNLOAD_PROMPT=0 NEXT_TELEMETRY_DISABLED=1
RUN corepack enable && pnpm install --frozen-lockfile --filter @zitadel/login... --filter @zitadel/zitadel...
# the API's TypeScript, generated from the protos (not published for this version) and built
RUN cd packages/zitadel-proto && pnpm run generate && cd ../zitadel-client && pnpm build
COPY overlay/ apps/login/
# what is too small to replace a file for; the build stops here when Zitadel changed that place
COPY patches/ /patches/
RUN git apply --verbose /patches/*.patch
RUN cd apps/login && pnpm build

# as Zitadel's own image (apps/login/Dockerfile)
FROM node:24-alpine
WORKDIR /app
RUN addgroup --system --gid 1001 nodejs && adduser --system --uid 1001 nextjs \
 && mkdir -p /.env-file && touch /.env-file/.env && chown -R nextjs:nodejs /.env-file
COPY --from=build --chown=nextjs:nodejs /src/apps/login/.next/standalone ./
USER nextjs
ENV HOSTNAME="::" \
    PORT="3000" \
    NODE_ENV="production" \
    NODE_OPTIONS="--use-openssl-ca --require /app/load-ssl-cert-dir.cjs" \
    SSL_CERT_FILE="/etc/ssl/certs/ca-certificates.crt" \
    ZITADEL_TLS_ENABLED="false" \
    OTEL_SERVICE_NAME="pta-login" \
    OTEL_EXPORTER_OTLP_PROTOCOL="http/protobuf"
EXPOSE 3000
HEALTHCHECK --interval=30s --timeout=10s --start-period=5s --retries=3 \
    CMD ["/usr/local/bin/node", "/app/healthcheck.mjs", "/ui/v2/login/ready"]
ENTRYPOINT ["/app/entrypoint.sh", "node", "apps/login/server.js"]
