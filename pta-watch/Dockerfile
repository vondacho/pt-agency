# The watcher's image, from its build (npm run build): one file, no node_modules needed.
FROM node:24-alpine
ENV NODE_ENV=production
WORKDIR /app
COPY dist/ dist/
USER node
# the page /alive; the health checks (/q/health)
EXPOSE 8080 9000
CMD ["node", "--enable-source-maps", "dist/watch.mjs"]
