# Contrat de l'API Evalio

Le contrat de l'API REST est **généré** depuis le code des contrôleurs et des DTO (springdoc-openapi) et **commité** dans [`openapi.json`](openapi.json) (OpenAPI 3.1). Les types TypeScript du front (`packages/shared/src/types.ts`, branche web `ven-302`) sont écrits à la main : ce document dit comment on vérifie qu'ils collent, et liste les écarts connus.

## Où lire la documentation

| Quoi | Où |
| --- | --- |
| Contrat versionné | [`docs/openapi.json`](openapi.json) |
| Swagger UI (essayer les routes) | <http://localhost:8080/swagger-ui.html> (profil `dev` seulement) |
| JSON généré à chaud | <http://localhost:8080/v3/api-docs> (profil `dev` seulement) |

Pour essayer une route protégée dans Swagger UI : ouvrir `http://localhost:8080/api/dev/login?as=22408751` (étudiant factice) ou `?as=dev-admin` (administrateur) dans un autre onglet, puis revenir sur Swagger UI : le cookie de session `EVALIO_SESSION` est envoyé tel quel (même origine). Pour les `POST`/`PATCH`, appeler d'abord `GET /api/auth/csrf` : Swagger UI recopie alors `XSRF-TOKEN` dans `X-XSRF-TOKEN`.

> Le lien est dans ce document et dans [`backend/README.md`](../backend/README.md). `frontend/README.md` n'est volontairement pas modifié ici : la branche web (`ven-302`) le réécrit, un changement ici ferait un conflit. Ajouter quand elle sera fusionnée : « Documentation de l'API : [`docs/contrat-api.md`](../docs/contrat-api.md) ».

## Dev seulement

- `application.yml` : `springdoc.api-docs.enabled=false` et `springdoc.swagger-ui.enabled=false`. `application-dev.yml` : les deux à `true`. `application-prod.yml` répète `false`.
- `OpenApiConfig.DevDocsSecurity` : une `SecurityFilterChain` `@Profile("dev & !prod")` `@Order(0)` ouvre `/v3/api-docs/**`, `/swagger-ui/**` et `/swagger-ui.html` en `GET`/`HEAD`, sans authentification. Elle n'existe pas dans les autres profils : ces URL tombent alors dans le `denyAll()` de la chaîne API (401 anonyme).
- Prouvé par `OpenApiDisabledInProdTest` (application complète en profil `prod`) : 404 ou 401 sur toutes ces URL, **même si** springdoc était réactivé par erreur (`springdoc.*.enabled=true`).

## Mettre à jour le contrat

```bash
cd backend
./gradlew test --tests '*OpenApiExportTest'   # réécrit ../docs/openapi.json
git add ../docs/openapi.json
```

`OpenApiExportTest` démarre l'application en profil `dev`, lit `/v3/api-docs`, vérifie les routes (toutes celles listées dans l'étude : `/api/me`, `/features`, `/settings`, `/semesters`, `/ressources[/{id}]`, `/ues[/{ueId}]`, `/dashboard`, `/search`, `/api/auth/csrf`, `/cas/login`, `/logout`, `/api/admin/sync[/runs[/{id}]]`, `/status`, `/audit`, `/retention/purge`), les réponses d'erreur et les champs, puis écrit le fichier. La CI (`backend.yml`) échoue si `docs/openapi.json` n'est pas à jour après le build.

Exclus du contrat : le faux login `/api/dev/login` (profil `dev`, visible dans Swagger UI mais pas un contrat : `springdoc.paths-to-exclude` dans le test) et les routes de `PrincipalTestController` (test, `@Hidden`).

`GET /api/me/export` (VEN-291, droit d'accès RGPD) n'est pas encore dans le fichier : voir « Routes sans équivalent » plus bas.

## Comment vérifier que les DTO collent à `types.ts` : option B

On a retenu l'option **B** de l'issue (tests Java sur les noms de champs), complétée par un garde-fou CI :

1. **Une classe de test par famille de DTO** compare `getRecordComponents()` à la liste des champs recopiée de `types.ts`, dans l'ordre : `StudentProfileDtoTest`, `SemesterDtoTest`, `ModuleDtoTest` (`GradeValue`, `Evaluation`, `ModuleSummary`, `ModuleDetail`), `UeDtoTest` (`UeSummary`, `UeDetail`, `UpcomingEvaluation`), `DashboardDtoTest` (`Dashboard`, `RecentGrade`, `EvolutionPoint`, `Attention`), `SearchHitDtoTest`. Les réglages (`UserSettings`) sont couverts par `SettingsControllerTest` et par `OpenApiExportTest`.
2. **`OpenApiExportTest`** refait la même vérification sur le *document OpenAPI* (les champs de `components.schemas`, dans l'ordre), et vérifie la nullabilité et les valeurs d'énumération des écarts listés plus bas. Les schémas portent le nom des types TypeScript (`StudentProfile`, `Evaluation`, `UeModuleSummary`…) et les `operationId` sont les méthodes d'`ApiContract` (`getMe`, `getDashboard`, `updateSettings`…).
3. **Garde-fou CI** (`.github/workflows/contrat-api.yml`) : une PR qui modifie `docs/openapi.json` sans modifier `packages/shared/src/types.ts` échoue, sauf label `api-sans-types` (route réservée à l'admin, champ purement interne). Inactif tant que `types.ts` n'est pas dans le dépôt.

**Pourquoi pas l'option A** (générer les types avec `openapi-typescript` et les comparer à `types.ts` en CI) : `types.ts` est écrit à la main avec ses propres noms et ses unions (`'TP' | 'DS' | …`), `UeDetail extends ModuleSummary`, etc. ; le fichier généré (`components["schemas"]`) a une autre forme, et les comparer demande un script de correspondance qu'il faudrait maintenir en plus. De plus `types.ts` n'est pas encore dans la branche de base. L'option B vérifie la même chose (noms et ordre des champs) sans dépendance Node côté backend. À reprendre quand `types.ts` sera sur `master` : générer `api.d.ts` depuis `docs/openapi.json` et faire échouer la CI sur toute différence de champs, de nullabilité ou d'énumération (la liste ci-dessous deviendrait la liste des exceptions acceptées).

## Écarts connus entre les DTO et `types.ts`

Chaque ligne est un écart **voulu et déjà testé** côté backend ; la colonne « À faire côté front » est la liste d'alignement.

### Forme (à corriger dans `types.ts`)

| # | Champ | `types.ts` | Backend (JSON) | À faire côté front | Source |
| --- | --- | --- | --- | --- | --- |
| 1 | `StudentProfile.group` | `string` | `string \| null` : `null` pour un étudiant sans inscription | `group: string \| null` (ou afficher « — ») | #19 (VEN-283) |
| 2 | `StudentProfile.currentSemesterId` | `string` | `string \| null` : `null` sans inscription | `currentSemesterId: string \| null` ; gérer l'absence de semestre | #19 (VEN-283) |
| 3 | `Evaluation.type` (et `RecentGrade.type`) | `'TP' \| 'DS' \| 'Projet' \| 'Soutenance'` | ajoute `'AUTRE'` (autorisé par la base) | ajouter `'AUTRE'` à `EvaluationType` | #24 (VEN-287) |
| 4 | `Evaluation.date` | `string` | `string \| null` (`eval_date` est nullable ; triée en dernier) | `date: string \| null` | #24 (VEN-287) |
| 5 | `UeDetail.modules[]` | `ModuleSummary[]` | `ModuleSummary` + `averageInUe: number \| null` | déclarer `UeModuleSummary extends ModuleSummary { averageInUe: number \| null }`, `UeDetail.modules: UeModuleSummary[]`, et utiliser `module.averageInUe ?? module.average` dans le simulateur | #26 (VEN-288) |
| 6 | `UeSummary.ects` | `number` | `number`, `0` si la base n'a pas de valeur (`ue.ects` nullable) | rien si `0` convient ; sinon `ects: number \| null` (à décider avec le backend) | #26 (VEN-288) |
| 7 | `UpcomingEvaluation.weightInModule` | `number` | `number`, `0` si la somme des coefficients du module est nulle | rien (le simulateur renvoie « impossible ») | #26 (VEN-288) |
| 8 | `Dashboard.lastSyncAt` | `string \| null` | `string \| null` : `null` tant qu'aucune synchronisation n'a réussi | rien : déjà `string \| null` dans `types.ts` ; n'afficher « Mis à jour le… » que si présent | #28 (VEN-289) |
| 9 | `GradeValue` | `GradeValue` | classe Java `GradeDto`, **même JSON** (schéma OpenAPI nommé `GradeValue`) | rien | #24 (VEN-287) |

Déjà alignés (rien à faire) : `Semester` (#23, `isCurrent` sérialisé sous ce nom), `SearchHit` (#27), `UserSettings` (#22 : `theme` en minuscules `light | dark | system`), `ModuleSummary`/`ModuleDetail` (hors `AUTRE`/`date`), `UeSummary`/`UeDetail`/`UpcomingEvaluation` (hors lignes 5 à 7), `RecentGrade`, `EvolutionPoint`, `Attention`.

### Comportement (même forme, valeurs à connaître)

| Sujet | Backend | Source |
| --- | --- | --- |
| Évaluation sans ligne de note | `grade = { status: 'ATT', score: null, maxScore: 20 }`, comptée dans `totalEvaluations` | #24 |
| `GradeValue.score` pour `ABS` | tel que stocké (`null` si ScoDoc n'en donne pas) ; les mocks du front mettent `0` | #24 |
| `isNew` | `true` si Evalio a vu la note après la connexion précédente de l'étudiant (les 7 derniers jours à la première connexion) ; seules `NOTE` et `ABS` peuvent l'être ; une note vue en `ATT` puis publiée n'est pas « nouvelle » | #24, #28 |
| `Semester.isCurrent` | strict (aujourd'hui entre `startDate` et `endDate`) ; `StudentProfile.currentSemesterId` retombe sur le semestre le plus récent hors période | #23 |
| `RecentGrade.date` | date de l'évaluation, sinon jour de première vue (jamais `null`) | #28 |
| `Dashboard.evolution` | un point par date de publication (`first_seen_at`) : un seul point après la première synchro ; le dernier point peut différer de `overallAverage` | #28 |
| `Dashboard.lastSyncAt` | global (dernier run `SUCCESS` ou `PARTIAL`), pas propre à l'étudiant | #28 |
| `PATCH /api/me/settings` | un champ `null` ou absent n'est pas modifié ; champ inconnu : 400 | #22 |
| `GET /api/me/dashboard` | `ETag` + `Cache-Control: no-cache, private` ; `If-None-Match` donne 304 sans corps | #28 |
| Nombres | `BigDecimal` sérialisés en nombres JSON (ex. `6.00`), jamais en chaînes | |

### Routes sans équivalent dans `types.ts`

- `GET /api/me/export` (`ExportFile` dans `types.ts`, VEN-291) : présente dans `types.ts` (`exportData`) mais **pas encore dans `docs/openapi.json`** si VEN-291 n'est pas fusionnée dans cette branche ; sera ajoutée à la prochaine régénération du fichier.
- `POST /api/auth/logout` : `LogoutResult.casLogoutUrl` correspond à l'en-tête de réponse `X-Cas-Logout-Url` (documenté dans le contrat, absent si le CAS est désactivé).
- `/api/admin/**` (`POST /sync`, `GET /sync/runs[/{id}]`, `/status`, `/audit`, `POST /retention/purge`) : pas de type TypeScript (pas d'écran admin) ; le contrat OpenAPI est la seule référence (`AdminStatus`, `SyncRun`, `PageResponse*`, `PurgeReport`, `AuditLogEntry`).
- `GET /api/auth/cas/login` : navigation, pas `fetch` (302 vers le CAS) ; `loginWithCas` de `ApiContract` redirige simplement la page.

## Erreurs

Toutes les erreurs (400, 401, 403, 404, 409, 5xx) sont des `application/problem+json` (RFC 9457) avec un champ `code` stable (`VALIDATION`, `NOT_FOUND`, `STUDENT_NOT_FOUND`, `CSRF`, `SYNC_RUNNING`…) : schéma `ProblemDetail` et réponses partagées `BadRequest`, `Unauthorized`, `Forbidden`, `NotFound`, `Conflict` dans `components` ; chaque route référence celles qu'elle peut produire (`@ApiResponse(ref = …)`).
