# syntax=docker/dockerfile:1

# Base image: node:22 on Debian, NOT node:22-alpine.
#
# @node-rs/argon2 is a native module. On musl (alpine) the installed prebuilt
# binary fails to load, and it fails on the FIRST HASH — so on the first
# registration in Phase 1, not at build time. The image is bigger; the failure
# mode it avoids is one nobody would have traced back to the base image.

# ── build ───────────────────────────────────────────────────────────────────
FROM node:22 AS build

WORKDIR /app

# Dependencies first: this layer is only invalidated when the lockfile moves,
# so editing a handler does not reinstall node_modules.
COPY package.json package-lock.json ./
RUN npm ci

COPY tsconfig.json ./
COPY src ./src
RUN npm run build

# ── runtime ─────────────────────────────────────────────────────────────────
FROM node:22 AS runtime

ENV NODE_ENV=production

WORKDIR /app

# `npm ci` inside the image, never a copy of the host's node_modules: those hold
# native binaries compiled for the host (Fedora here) and may not load.
COPY package.json package-lock.json ./
RUN npm ci --omit=dev && npm cache clean --force

COPY --from=build /app/dist ./dist

# Nothing here needs root.
USER node

EXPOSE 3000

# Reads PORT at runtime rather than hardcoding 3000, so changing the variable
# does not silently leave the healthcheck probing the wrong port.
HEALTHCHECK --interval=15s --timeout=3s --start-period=10s --retries=3 \
  CMD node -e "fetch('http://127.0.0.1:'+(process.env.PORT||3000)+'/health').then(r=>process.exit(r.ok?0:1)).catch(()=>process.exit(1))"

# No `npm start`: npm adds a process between the init system and the server, and
# it swallows signals, so `docker compose stop` waits the full 10 s timeout.
CMD ["node", "dist/index.js"]
