# syntax=docker/dockerfile:1
FROM node:24-alpine AS base
WORKDIR /app
ENV NEXT_TELEMETRY_DISABLED=1

FROM base AS dependencies
COPY package.json package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci

FROM base AS build
ARG NEXT_PUBLIC_AUTH_SERVICE_URL=""
ARG NEXT_PUBLIC_EVENT_SERVICE_URL=""
ARG NEXT_PUBLIC_BOOKING_SERVICE_URL=""
ARG NEXT_PUBLIC_OTEL_COLLECTOR_URL="/otel"
ENV NEXT_PUBLIC_AUTH_SERVICE_URL=${NEXT_PUBLIC_AUTH_SERVICE_URL} \
    NEXT_PUBLIC_EVENT_SERVICE_URL=${NEXT_PUBLIC_EVENT_SERVICE_URL} \
    NEXT_PUBLIC_BOOKING_SERVICE_URL=${NEXT_PUBLIC_BOOKING_SERVICE_URL} \
    NEXT_PUBLIC_OTEL_COLLECTOR_URL=${NEXT_PUBLIC_OTEL_COLLECTOR_URL}
COPY --from=dependencies /app/node_modules ./node_modules
COPY . .
RUN npm run build

FROM base AS production
ENV NODE_ENV=production HOSTNAME=0.0.0.0 PORT=3000
RUN apk upgrade --no-cache && rm -rf /opt/yarn-* /usr/local/lib/node_modules /usr/local/bin/corepack /usr/local/bin/np[mx] /usr/local/bin/yarn*
COPY --from=build --chown=1000:1000 /app/.next/standalone ./
COPY --from=build --chown=1000:1000 /app/.next/static ./.next/static
USER 1000:1000
EXPOSE 3000
CMD ["node", "server.js"]
