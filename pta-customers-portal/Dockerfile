# The portal's image, from its build (npm run build): the server is one bundle, no node_modules needed.
FROM node:24-alpine
ENV NODE_ENV=production PORT=8080 PTA_MANAGEMENT_PORT=9000
WORKDIR /app
COPY dist/ dist/
COPY webui/dist/webui/browser/ webui/dist/webui/browser/
# the built-in brand files (logo, banner, favicon, theme), served when the business has none
COPY brand/ brand/
USER node
# the site; the health checks (/q/health)
EXPOSE 8080 9000
CMD ["node", "--enable-source-maps", "dist/server.mjs"]
