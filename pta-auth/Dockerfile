# PT Agency's Keycloak for production: Keycloak with the agency's sign-in pages (theme pta) and the realm pta,
# imported at the first start. The same Keycloak version as in development (compose-devservices.yml).
#
# Runtime configuration (environment), see README.md:
#   KC_DB_URL, KC_DB_USERNAME, KC_DB_PASSWORD     Keycloak's PostgreSQL database
#   KC_HOSTNAME                                   public URL of Keycloak, e.g. https://auth.ptagency.ch
#   KC_BOOTSTRAP_ADMIN_USERNAME, ..._PASSWORD     first admin, at the first start only
#   PTA_WWW_URL, PTA_WWW_CLIENT_SECRET            pta-www's public URL and client secret (realm import)
#   PTA_BACKOFFICE_URL, PTA_BACKOFFICE_CLIENT_SECRET
#   PTA_WORKSPACE_URL, PTA_WORKSPACE_CLIENT_SECRET
#   PTA_CONSOLE_URL, PTA_CONSOLE_CLIENT_SECRET
#   PTA_REGISTRATION_CLIENT_SECRET                pta-www links new accounts with this client (sign-up)
#   PTA_SMTP_HOST, PTA_SMTP_PORT, PTA_SMTP_FROM, PTA_SMTP_USERNAME, PTA_SMTP_PASSWORD   sign-up and password e-mails
#   PTA_BRAND_NAME, PTA_DEFAULT_LOCALE            the instance's name and default language (realm import)
#   PTA_BRAND_LOGO_URL, PTA_BRAND_CSS_URL         optional: its logo and colours, served by its site (theme)
ARG KEYCLOAK_VERSION=26.7.4

FROM quay.io/keycloak/keycloak:${KEYCLOAK_VERSION} AS builder
# build-time options: the database vendor, health and metrics (on the management port 9000)
ENV KC_DB=postgres
ENV KC_HEALTH_ENABLED=true
ENV KC_METRICS_ENABLED=true
# one pod: a local cache, no cluster (user sessions are in the database, a restart signs nobody out)
ENV KC_CACHE=local
COPY --chown=keycloak:keycloak themes/pta /opt/keycloak/themes/pta
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:${KEYCLOAK_VERSION}
COPY --from=builder /opt/keycloak/ /opt/keycloak/
ENV KC_CACHE=local
# memory: the heap from the container's limit, at most half of it (the rest: metaspace, code cache, threads), and
# reserved as it grows rather than at the start. The collector stays Keycloak's (G1, in its JAVA_OPTS): another one
# in JAVA_OPTS_APPEND stops the JVM at its start (multiple garbage collectors selected)
ENV JAVA_OPTS_KC_HEAP="-XX:InitialRAMPercentage=10 -XX:MaxRAMPercentage=50"
# imported by --import-realm when the realm does not exist yet (an existing realm is left as it is)
COPY --chown=keycloak:keycloak realm/prod/pta-realm.json /opt/keycloak/data/import/pta-realm.json
EXPOSE 8443 9000
ENTRYPOINT ["/opt/keycloak/bin/kc.sh"]
CMD ["start", "--optimized", "--import-realm"]
