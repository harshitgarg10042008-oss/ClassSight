# Multi-stage Next.js 14 standalone build.
# Use /opt/frontend (not /app) because Next 14 App Router path matching collides with a parent "/app" workdir.
FROM node:22-slim AS deps
WORKDIR /opt/frontend
COPY package.json package-lock.json ./
RUN npm ci

FROM node:22-slim AS builder
WORKDIR /opt/frontend
COPY --from=deps /opt/frontend/node_modules ./node_modules
COPY . .

ARG NEXT_PUBLIC_DEMO_DATA=true
ARG NEXT_PUBLIC_DEMO_PLAN=essential
ARG NEXT_PUBLIC_API_BASE_URL=http://localhost:8080
ARG NEXT_PUBLIC_DEV_HINTS=false
ENV NEXT_PUBLIC_DEMO_DATA=${NEXT_PUBLIC_DEMO_DATA}
ENV NEXT_PUBLIC_DEMO_PLAN=${NEXT_PUBLIC_DEMO_PLAN}
ENV NEXT_PUBLIC_API_BASE_URL=${NEXT_PUBLIC_API_BASE_URL}
ENV NEXT_PUBLIC_DEV_HINTS=${NEXT_PUBLIC_DEV_HINTS}
ENV NEXT_TELEMETRY_DISABLED=1

RUN npm run build

FROM node:22-slim AS runner
WORKDIR /opt/frontend
ENV NODE_ENV=production
# Force Next.js standalone server to bind on all interfaces (0.0.0.0)
# so it is reachable via localhost on the host machine.
ENV HOSTNAME=0.0.0.0
ENV PORT=3000
ENV NEXT_TELEMETRY_DISABLED=1

RUN apt-get update \
 && apt-get install -y --no-install-recommends wget \
 && rm -rf /var/lib/apt/lists/* \
 && groupadd --system --gid 1001 nodejs \
 && useradd --system --uid 1001 --gid nodejs nextjs \
 && mkdir -p .next \
 && chown nextjs:nodejs .next

COPY --from=builder /opt/frontend/public ./public
COPY --from=builder --chown=nextjs:nodejs /opt/frontend/.next/standalone ./
COPY --from=builder --chown=nextjs:nodejs /opt/frontend/.next/static ./.next/static

USER nextjs
EXPOSE 3000
CMD ["node", "server.js"]
