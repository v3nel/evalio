<div align="center">

# Evalio

**Consulte tes notes simplement, clairement, en un coup d'œil.**

Plateforme web de consultation des notes pour les étudiants du BUT Informatique — IUT Montpellier-Sète.

<!-- Activité du dépôt -->
![Lignes de code](https://img.shields.io/endpoint?url=https://gist.githubusercontent.com/v3nel/dc8aa89871a1c0778285a89a41c26fb9/raw/evalio-loc.json)
![Taille du dépôt](https://img.shields.io/github/repo-size/v3nel/evalio?color=E7314B)
![Langages](https://img.shields.io/github/languages/count/v3nel/evalio?color=4BC2BC)
![Langage principal](https://img.shields.io/github/languages/top/v3nel/evalio)
![Dernier commit](https://img.shields.io/github/last-commit/v3nel/evalio)
![Commits](https://img.shields.io/github/commit-activity/m/v3nel/evalio?label=commits%2Fmois)
![Issues](https://img.shields.io/github/issues/v3nel/evalio)
![Pull requests](https://img.shields.io/github/issues-pr/v3nel/evalio)

<!-- CI -->
[![Backend CI](https://github.com/v3nel/evalio/actions/workflows/backend.yml/badge.svg?branch=master)](https://github.com/v3nel/evalio/actions/workflows/backend.yml)
<!-- [![Frontend CI](https://github.com/v3nel/evalio/actions/workflows/frontend.yml/badge.svg?branch=master)](https://github.com/v3nel/evalio/actions/workflows/frontend.yml) -->

<!-- Stack -->
![Java](https://img.shields.io/badge/Java-25-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?logo=postgresql&logoColor=white)
![React](https://img.shields.io/badge/React-61DAFB?logo=react&logoColor=black)
![TypeScript](https://img.shields.io/badge/TypeScript-3178C6?logo=typescript&logoColor=white)
![Vite](https://img.shields.io/badge/Vite-8-646CFF?logo=vite&logoColor=white)
![Tailwind CSS](https://img.shields.io/badge/Tailwind%20CSS-06B6D4?logo=tailwindcss&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-2496ED?logo=docker&logoColor=white)

</div>

---

> [!NOTE]
> Projet étudiant **non officiel**, développé par un étudiant délégué de promo. Evalio n'est pas un service de l'Université de Montpellier.

## Sommaire

- [Fonctionnalités](#fonctionnalités)
- [Stack technique](#stack-technique)
- [Architecture du monorepo](#architecture-du-monorepo)
- [Démarrage rapide](#démarrage-rapide)
- [Feature flags (ConfigCat)](#feature-flags-configcat)
- [Scripts utiles](#scripts-utiles)
- [Tests](#tests)
- [CI/CD](#cicd)
- [Données personnelles (RGPD)](#données-personnelles-rgpd)
- [Feuille de route](#feuille-de-route)
- [Contribuer](#contribuer)
- [Licence](#licence)

## Fonctionnalités

- 📊 **Consultation des notes** par semestre, UE et ressource
- 🧮 **Moyennes calculées** automatiquement avec les coefficients (jamais stockées)
- 📈 **Graphiques de progression**
- 🏷️ Gestion des statuts **ABS / ABJ / DISP**
- 👩‍🏫 **Espace enseignant** : saisie, import et publication des évaluations
- 🕓 **Historique** des modifications de notes
- 🔐 **Authentification** via l'ENT (CAS), si l'IUT l'autorise
- 🛡️ **Journal d'accès** et gestion du consentement (RGPD)

## Stack technique

| Couche | Technologies |
| --- | --- |
| **Backend** | Java 25, Spring Boot 4.2 (Web, Data JPA, Security, Validation, Actuator), Flyway |
| **Base de données** | PostgreSQL (Docker en local) |
| **Frontend** | React, Vite, TypeScript, React Router, TanStack Query, Tailwind CSS, shadcn/ui, Recharts |
| **Feature flags** | ConfigCat (SDK Java, évaluation côté backend) |
| **Qualité** | JUnit 5, Testcontainers, ESLint, Vitest |
| **CI/CD** | GitHub Actions (workflows filtrés par `paths`) |

## Architecture du monorepo

```text
evalio/
├── backend/                 # API REST Spring Boot
│   ├── src/main/java/...    # organisation par feature (note/, evaluation/, auth/…)
│   ├── src/main/resources/
│   │   ├── application.yml
│   │   └── db/migration/    # migrations Flyway (V1__init.sql, …)
│   └── src/test/
├── frontend/                # SPA React + Vite
│   └── src/
│       ├── features/
│       ├── components/
│       └── lib/
├── docs/                    # cahier des charges, schéma BDD, maquettes
├── compose.yaml             # PostgreSQL local
└── .github/workflows/       # backend.yml, frontend.yml
```

```mermaid
flowchart LR
  U[Navigateur] -->|HTTPS| F[Frontend React]
  F -->|REST /api| B[Backend Spring Boot]
  B -->|JPA| D[(PostgreSQL)]
  B -.->|SSO| C[CAS / ENT]
```

## Démarrage rapide

### Prérequis

- JDK 25
- Bun (ou Node.js LTS)
- Docker Desktop

### 1. Cloner

```bash
git clone https://github.com/v3nel/evalio.git
cd evalio
```

### 2. Base de données

```bash
cp .env.example .env   # puis renseigner les variables
docker compose up -d
```

### 3. Backend

```bash
cd backend
./mvnw spring-boot:run      # ou ./gradlew bootRun
```

L'API écoute sur `http://localhost:8080`. Pour vérifier qu'elle tourne : `http://localhost:8080/actuator/health`.

### 4. Frontend

```bash
cd frontend
npm install          # ou bun install
npm run dev
```

L'application est disponible sur `http://localhost:5173`. Par défaut elle utilise des **données mock** (maquettes Figma, sans backend). Pour interroger l'API Spring :

```bash
VITE_USE_MOCK=false npm run dev
```

Le proxy Vite envoie `/api` vers `http://localhost:8080`. Détail des routes, du client typé et des contrats API : [`frontend/README.md`](frontend/README.md).

## Feature flags (ConfigCat)

Les flags sont évalués **uniquement côté backend** (SDK Java). Le navigateur n'embarque pas ConfigCat : il lit les flags d'interface via `GET /api/me/features`, qui renvoie un objet `{ [clé]: boolean }`. Les flags qui touchent aux données ou aux droits ne sont pas dans cette réponse.

| Variable | Défaut | Rôle |
| --- | --- | --- |
| `CONFIGCAT_SDK_KEY` | vide | Clé SDK. Absente ou vide : mode local, aucun appel réseau. Jamais commitée. |
| `configcat.poll-interval-seconds` | `60` | Intervalle du polling automatique quand la clé est définie. |
| `EVALIO_FEATURE_FLAGS_USER_SALT` | `dev-salt` (obligatoire en prod) | Sel secret du HMAC-SHA256 qui pseudonymise l'identifiant envoyé à ConfigCat. |

ConfigCat ne reçoit **aucune donnée personnelle** : l'identifiant de l'utilisateur est `HMAC-SHA256(id du compte Evalio, sel)` en hexadécimal (stable d'une connexion à l'autre, impossible à relier au compte sans le sel), et seuls les rôles (`ROLE_STUDENT`, `ROLE_ADMIN`) partent en attribut `roles` pour le ciblage. Ni e-mail, ni nom, ni `cas_uid`.

En mode local, les valeurs viennent de `backend/src/main/resources/application.properties` (`evalio.feature-flags.defaults[...]`), avec repli sur le défaut déclaré dans l'enum `FeatureFlag`.

| Clé | Où | Défaut | Effet |
| --- | --- | --- | --- |
| `beta-promotion-comparison` | UI | `false` | Affiche l'écart avec la promotion sur le détail d'une ressource. Masqué par défaut. |
| `grades-export` | Serveur | `false` | Réservé à un export des notes. N'est pas envoyé au front. |

Ajouter un flag :

1. Déclarer la clé, le défaut et `exposedToUi` dans `backend/src/main/java/fr/evalio/backend/featureflags/FeatureFlag.java`.
2. Côté serveur, appeler `featureFlags.isEnabled(FeatureFlag.MA_CLE)`. Un flag métier reste `exposedToUi = false`.
3. Pour un flag d'UI, le lire dans le front avec `useFeatureFlag('ma-cle', false)` (défaut identique). La clé part au navigateur via `GET /api/me/features`.
4. Créer la même clé dans le dashboard ConfigCat pour le pilotage distant.
5. En local sans clé, depuis `backend/` : `./gradlew bootRun --args='--evalio.feature-flags.defaults[ma-cle]=true'`.

Le User ConfigCat est construit à partir de l'utilisateur authentifié (identifiant, courriel s'il est dans le login, rôles). Sans session, le flag est évalué sans ciblage.

## Scripts utiles

| Commande | Rôle |
| --- | --- |
| `docker compose up -d` | Lance PostgreSQL |
| `./mvnw spring-boot:run` | Lance l'API |
| `./mvnw verify` | Tests backend (dont Testcontainers) |
| `npm run dev` / `bun run dev` | Serveur de dev du frontend |
| `npm run build` / `bun run build` | Build de production du frontend |
| `npm run lint` / `bun run lint` | ESLint |

## Tests

- **Backend** : tests de tranches (`@WebMvcTest`, `@DataJpaTest`) et tests d'intégration sur un vrai PostgreSQL avec Testcontainers.
- **Frontend** : Vitest et Testing Library.

## CI/CD

Il y a deux workflows indépendants, déclenchés seulement quand leur dossier change :

- `backend.yml` : build, tests et analyse, sur `backend/**`
- `frontend.yml` : lint, typecheck, tests et build, sur `frontend/**`

S'y ajoutent `backend-image.yml` (image GHCR au tag `v*`), `deploy-config.yml` (contrôle de `deploy/`, `compose.prod.yaml` et du modèle `.env.prod.example`) et `deploy-prod.yml` (déploiement SSH au tag `v*`, inerte tant qu'il n'est pas configuré).

## Production (Docker)

```bash
cp deploy/.env.prod.example .env.prod   # renseigner les secrets (fichier ignoré par git)
docker compose --env-file .env.prod -f compose.prod.yaml up -d
```

`compose.prod.yaml` lance PostgreSQL (`db`), l'API (`api`, image `ghcr.io/v3nel/evalio-backend` publiée au tag `v*` par `backend-image.yml`) et Caddy (`proxy`, image construite depuis `frontend/Dockerfile` : build Vite + Caddy) qui gère le TLS, sert le SPA et relaie `/api`, `/login/cas` et `/actuator/health` ([`deploy/Caddyfile`](deploy/Caddyfile)). Seul le proxy publie des ports (80/443) ; la base et le port de management 8081 restent internes.

Mise en ligne complète (serveur durci, domaine HTTPS, secrets, URL CAS, déploiement, rollback, smoke test) : [`docs/deploiement.md`](docs/deploiement.md).

## Données personnelles (RGPD)

Les notes sont des **données personnelles**. Le projet applique :

- la **minimisation** : seules les données nécessaires sont collectées ;
- un **contrôle d'accès strict** : chaque étudiant ne voit que ses propres notes ;
- la **journalisation** des accès et l'**historique** des modifications ;
- une **durée de conservation** limitée et le respect des droits d'accès, de rectification et d'effacement.

La mise en production est conditionnée à l'accord de l'IUT, sur la source des données comme sur l'authentification CAS.

## Feuille de route

- [x] Choix de la stack
- [x] Modélisation de la base de données
- [ ] Validations auprès de l'IUT
- [ ] Setup du monorepo et de la CI
- [ ] Authentification
- [ ] Consultation des notes (MVP)
- [ ] Espace enseignant
- [ ] Déploiement

Le détail complet est dans [`docs/evalio-cahier-des-charges.md`](docs/evalio-cahier-des-charges.md).

## Contribuer

1. Crée une branche : `feat/ma-fonctionnalite`
2. Écris tes commits au format [Conventional Commits](https://www.conventionalcommits.org/fr/)
3. Ouvre une pull request vers `master`

## Licence

À définir.

---

<div align="center">
Fait avec ❤️ à Montpellier par <a href="https://github.com/v3nel">@v3nel</a>
</div>
