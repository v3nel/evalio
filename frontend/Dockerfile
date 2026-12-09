# syntax=docker/dockerfile:1
#
# Image « proxy » de production : Caddy + build statique du front.
#   docker build -f frontend/Dockerfile -t evalio-front:dev .
#
# Contexte de build = RACINE du dépôt : le front est un workspace npm (package.json et package-lock.json à la racine)
# qui dépend de @evalio/shared (packages/shared). Ce qui entre dans le contexte est filtré par
# frontend/Dockerfile.dockerignore (prioritaire sur un .dockerignore de la racine).
#
# Le build Vite est fait ici (étape 1) plutôt que sur le serveur : pas de Node ni de « npm run build » manuel en prod,
# et le front servi correspond exactement au commit de l'image. La configuration Caddy n'est PAS dans l'image : elle
# est montée depuis deploy/Caddyfile par compose.prod.yaml (modifiable sans reconstruire).

# --- Étape 1 : build du front ---
FROM node:24-alpine AS build
WORKDIR /app

# Manifestes d'abord (cache des dépendances). npm ci vérifie le lockfile contre TOUS les workspaces déclarés : le
# manifeste du mobile est copié, mais seules les dépendances du front (et de @evalio/shared) sont installées.
COPY package.json package-lock.json ./
COPY frontend/package.json frontend/
COPY packages/shared/package.json packages/shared/
COPY mobile/package.json mobile/
RUN npm ci --no-audit --no-fund --workspace frontend

COPY packages/shared packages/shared
COPY frontend frontend
# En prod, le front interroge le vrai backend, sur la même origine (pas de CORS) : /api est relayé par Caddy.
ARG VITE_API_MODE=http
ARG VITE_API_BASE_URL=
ENV VITE_API_MODE=${VITE_API_MODE} \
	VITE_API_BASE_URL=${VITE_API_BASE_URL}
RUN npm run build --workspace frontend

WORKDIR /app/frontend
# Empreintes CSP des scripts inline de index.html (ex. détection du thème avant le premier rendu). Elles sont
# calculées sur le fichier réellement servi, pour que la CSP du Caddyfile n'ait jamais une empreinte périmée.
# Le fichier généré appelle le snippet (spa_csp) défini dans deploy/Caddyfile.
RUN node --input-type=module <<'EOF'
import { createHash } from 'node:crypto'
import { readFileSync, writeFileSync } from 'node:fs'

const html = readFileSync('dist/index.html', 'utf8')
const hashes = [...html.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/g)]
  .map(([, body]) => `'sha256-${createHash('sha256').update(body, 'utf8').digest('base64')}'`)
writeFileSync('csp-script-hashes.caddy', `import spa_csp "${hashes.join(' ')}"\n`)
console.log(`CSP : ${hashes.length} script(s) inline`, hashes)
EOF

# --- Étape 2 : Caddy ---
FROM caddy:2-alpine
COPY --from=build /app/frontend/dist /srv/front
COPY --from=build /app/frontend/csp-script-hashes.caddy /etc/caddy/generated/csp-script-hashes.caddy
