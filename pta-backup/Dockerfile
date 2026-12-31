# The backup's image, from its build (npm run build): PostgreSQL's own tools and a server of the same version, in which
# each backup is restored before it counts, and Node for the program, one bundle.
# Its PostgreSQL must be the databases' major version, or newer.
FROM node:24-trixie-slim AS node
FROM postgres:18-trixie
COPY --from=node /usr/local/bin/node /usr/local/bin/node
ENV NODE_ENV=production
WORKDIR /app
COPY dist/ dist/
# postgres
USER 999
ENTRYPOINT []
CMD ["node", "--enable-source-maps", "dist/backup.mjs"]
