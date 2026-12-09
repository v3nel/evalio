# Evalio — Backend

API REST Spring Boot 4.2 (Java 25, Gradle, PostgreSQL, Flyway, ConfigCat).

## Prérequis

- JDK 25
- Docker Desktop (pour PostgreSQL local et Testcontainers)

## Démarrage rapide (local)

```bash
cp .env.example .env   # optionnel : surcharger les valeurs locales
./gradlew bootRun
```

- `./gradlew bootRun` active le profil `dev` (réglé dans `build.gradle.kts`, sauf si `SPRING_PROFILES_ACTIVE` est défini). Il n'y a **pas** de profil par défaut dans `application.yml` : un JAR ou une image lancés sans profil refusent de démarrer au lieu d'activer le faux login de dev. Depuis l'IDE, lancer `BackendApplication` avec le profil actif `dev` (ou `SPRING_PROFILES_ACTIVE=dev`).
- `spring-boot-docker-compose` (dépendance `developmentOnly`, exclue du JAR de prod) démarre automatiquement le conteneur PostgreSQL 17 défini dans [`compose.yaml`](compose.yaml).
- L'API écoute sur `http://localhost:8080` (santé : `GET /actuator/health`, feature flags UI : `GET /api/me/features`).

## Tests

```bash
./gradlew test
```

Les tests d'intégration utilisent Testcontainers avec l'image figée `postgres:17`.

## Profils & configuration

La configuration est externalisée dans `src/main/resources/` :

| Fichier | Rôle |
| --- | --- |
| `application.yml` | Configuration commune (`ddl-auto: validate`, `open-in-view: false`, aucun profil par défaut, ConfigCat, défauts privacy/retention) |
| `application-dev.yml` | Développement local (Docker Compose activé, valeurs factices non sensibles) |
| `application-test.yml` | Tests automatisés (Docker Compose désactivé, Testcontainers utilisé) |
| `application-prod.yml` | Production (`SPRING_PROFILES_ACTIVE=prod`, variables d'environnement obligatoires, `forward-headers-strategy: framework`, arrêt gracieux) |

Les propriétés applicatives sous `evalio.*` sont typées et validées au démarrage via [`EvalioProperties`](src/main/java/fr/evalio/backend/config/EvalioProperties.java). Toute propriété obligatoire manquante fait échouer le démarrage en production.

## Image Docker

```bash
docker build -t evalio-backend:dev .
```

Build multi-étapes ([`Dockerfile`](Dockerfile)) : Gradle sur JDK 25, JRE 25 minimal assemblé par `jlink` (modules détectés par `jdeps` + modules chargés par réflexion), puis Alpine avec le JAR découpé en couches. L'image tourne en utilisateur non root (UID 10001), en profil `prod` par défaut, et son `HEALTHCHECK` interroge `http://127.0.0.1:8081/actuator/health/liveness` (port de management). Déploiement complet : `compose.prod.yaml` à la racine.

## Documentation de l'API (OpenAPI)

L'API est documentée automatiquement par [springdoc-openapi](https://springdoc.org/) (série 3.x, celle de Spring Boot 4), **en profil `dev` uniquement** :

- Swagger UI : <http://localhost:8080/swagger-ui.html> (ouvrir `/api/dev/login?as=dev-admin` dans un autre onglet pour essayer les routes protégées) ;
- JSON : <http://localhost:8080/v3/api-docs>.

En production ces URL répondent 404 ou 401. Le contrat est exporté dans [`docs/openapi.json`](../docs/openapi.json) et régénéré par `./gradlew test --tests '*OpenApiExportTest'` (la CI échoue s'il n'est pas à jour). Détails, vérification contre `types.ts` et écarts connus : [`docs/contrat-api.md`](../docs/contrat-api.md).

## Contribution

- Branche principale : `master`
- Créez une branche par fonctionnalité (`feat/...`, `fix/...`) et ouvrez une PR vers `master`.
