# syntax=docker/dockerfile:1
#
# Image « proxy » de production : Caddy + build statique du front.
#   docker build -t evalio-front:dev frontend/
#
# Le build Vite est fait ici (étape 1) plutôt que sur le serveur : pas de Node ni de « npm run build » manuel en prod,
# et le front servi correspond exactement au commit de l'image. La configuration Caddy n'est PAS dans l'image : elle
# est montée depuis deploy/Caddyfile par compose.prod.yaml (modifiable sans reconstruire).

# --- Étape 1 : build du front ---
FROM node:24-alpine AS build
WORKDIR /app

COPY package.json package-lock.json ./
RUN npm ci --no-audit --no-fund

COPY . .
# En prod, le front interroge le vrai backend, sur la même origine (pas de CORS) : /api est relayé par Caddy.
ARG VITE_USE_MOCK=false
ARG VITE_API_BASE_URL=
ENV VITE_USE_MOCK=${VITE_USE_MOCK} \
	VITE_API_BASE_URL=${VITE_API_BASE_URL}
RUN npm run build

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
COPY --from=build /app/dist /srv/front
COPY --from=build /app/csp-script-hashes.caddy /etc/caddy/generated/csp-script-hashes.caddy
