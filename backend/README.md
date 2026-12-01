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

- Le profil `dev` est actif par défaut en local (`spring.profiles.default: dev`).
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
| `application.yml` | Configuration commune (`ddl-auto: validate`, `open-in-view: false`, profil par défaut `dev`, ConfigCat, défauts privacy/retention) |
| `application-dev.yml` | Développement local (Docker Compose activé, valeurs factices non sensibles) |
| `application-test.yml` | Tests automatisés (Docker Compose désactivé, Testcontainers utilisé) |
| `application-prod.yml` | Production (`SPRING_PROFILES_ACTIVE=prod`, variables d'environnement obligatoires) |

Les propriétés applicatives sous `evalio.*` sont typées et validées au démarrage via [`EvalioProperties`](src/main/java/fr/evalio/backend/config/EvalioProperties.java). Toute propriété obligatoire manquante fait échouer le démarrage en production.

## Contribution

- Branche principale : `master`
- Créez une branche par fonctionnalité (`feat/...`, `fix/...`) et ouvrez une PR vers `master`.
