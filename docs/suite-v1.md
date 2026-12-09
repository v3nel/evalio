# Suite de la V1 (backlog après la mise en production)

> L'issue VEN-301 renvoie à la liste « Optionnel » de `etude.md` § 7. **`docs/etude.md` n'existe pas dans le dépôt** : cette liste est
> reconstruite à partir de l'issue (RLS, Spring Session JDBC, notifications, Single Logout, espace enseignant), des analyses laissées dans les PR
> (#31 pour RLS, #20 pour le mobile, #32 pour les risques résiduels) et de ce que la checklist a mis au jour. Rien ici n'est engagé : ce sont des
> propositions à transformer en issues Linear.

Priorités : **P1** avant le premier 20 août (2027) ou avant d'ouvrir à toute l'IUT ; **P2** dans les premiers mois ; **P3** plus tard.

| # | Sujet | Prio | Pourquoi |
| --- | --- | --- | --- |
| 1 | Dry-run de purge avant l'échéance | **P1** | impossible à tester en prod avant le 20 août |
| 2 | gitleaks et scan de vulnérabilités en CI | **P1** | preuves faites à la main pour la V1 |
| 3 | Spring Session JDBC | **P1** | un déploiement déconnecte tout le monde |
| 4 | Test de bout en bout front, backend, CAS | **P1** | rien ne relie aujourd'hui le vrai front au vrai backend |
| 5 | Contrôle de contrat « option A » | P2 | les écarts `types.ts` sont gérés à la main |
| 6 | Changements backend pour l'authentification mobile | P2 | WebView CAS, pas de navigateur système |
| 7 | Notifications distantes (push) | P2 | seules des notifications locales existent |
| 8 | `DELETE /api/me` | P2 | droit à l'effacement avant la purge annuelle |
| 9 | CAS Single Logout éprouvé | P2 | écrit mais jamais essayé contre le vrai CAS |
| 10 | Row Level Security | P3 | défense en profondeur de l'isolation |
| 11 | Espace enseignant | P3 | nouveau périmètre fonctionnel et juridique |
| 12 | Limitation de débit durcie (Redis, IPv6, `/login/cas`) | P3 | risques résiduels R1 à R5 |
| 13 | Écran d'administration | P3 | l'admin passe par l'API |
| 14 | Prometheus et Grafana | P3 | prévu par la supervision |

## P1

### 1. Dry-run de purge avant l'échéance

`RetentionService.doPurge` refuse **même un dry-run** tant que `academic_year.purge_on` n'est pas atteint (`409`, `RetentionIT.openYearGives409`). Le premier
dry-run réel ne peut donc avoir lieu que le **20 août 2027** à partir de minuit, et le job de purge passe à **3 h** le même jour : la fenêtre est de trois heures,
pour une opération irréversible. Proposition : autoriser `dryRun=true` sur une année pas encore due (le comptage ne dépend pas de la date, sauf les bornes
de journaux), en gardant le refus pour `dryRun=false`. Cela change le contrat de `POST /api/admin/retention/purge` (409 devient 200 en dry-run) : régénérer
`docs/openapi.json`, adapter `RetentionIT` et `AdminRetentionControllerTest`, et mettre à jour [`rgpd/politique-retention.md`](rgpd/politique-retention.md) § 3.2.
Preuve attendue : un dry-run sur l'année en cours dans la checklist (D5), répété chaque trimestre.

### 2. gitleaks et scan de vulnérabilités en CI

La revue de sécurité (R7) l'avait demandé : gitleaks n'est lancé qu'à la main (aucune fuite trouvée par gitleaks 8.30.1 sur toutes les branches, voir la
checklist S6). Ajouter à la CI :

- `gitleaks/gitleaks-action` (ou `docker run zricethezav/gitleaks git --log-opts=--all`) sur chaque PR ;
- un scan de dépendances du JAR (Trivy `rootfs` sur `BOOT-INF/lib`, ce qui a trouvé les deux CVE Bouncy Castle) en échec à partir de HIGH, et
  `npm audit --omit=dev` pour le web et le mobile ; Dependabot (déjà actif) propose les montées.

### 3. Spring Session JDBC

Les sessions vivent dans la mémoire de l'unique réplica : chaque déploiement, redémarrage ou panne **déconnecte tous les étudiants**, et deux réplicas sont
impossibles. Avec `spring-session-jdbc` (table dans PostgreSQL, nouvelle migration **V7**, jamais V1 à V6) : les sessions survivent aux redémarrages et le
déploiement sans coupure devient possible. À traiter en même temps :

- la correspondance **ticket CAS vers session** de `CasSessionMappingStorage` (Single Logout) est aussi en mémoire : à persister ou à retrouver par la session JDBC ;
- `maximumSessions(1)` et le `SessionRegistry` doivent utiliser un registre compatible JDBC ;
- les sessions contiennent un `CasAuthenticationToken` : vérifier la sérialisation (et que rien de personnel inutile n'y est stocké, voir la politique de rétention) ;
- ajouter la table de sessions à la purge (`RetentionSchemaGuardTest` échoue sinon, ce qui est voulu) et à la politique de rétention.

### 4. Test de bout en bout front, backend, CAS

Le parcours complet (checklist F2) n'est testé que contre un backend simulé côté front. Ajouter une CI qui démarre le backend en profil `dev` (faux login, données
factices), construit le front en `VITE_API_MODE=http` et joue le parcours avec un navigateur piloté (Playwright) : connexion, tableau de bord, UE, ressource, paramètres,
export, déconnexion, y compris la copie `XSRF-TOKEN` vers `X-XSRF-TOKEN`. Un second scénario avec un CAS de test (conteneur) couvrirait la redirection et le retour de ticket.
À faire avec l'adaptation de `frontend/Dockerfile` aux workspaces npm (checklist F1) : la CI construirait aussi l'image du proxy.

## P2

### 5. Contrôle de contrat « option A »

Aujourd'hui (option B, [`contrat-api.md`](contrat-api.md)) : des tests Java comparent les champs des DTO à une liste recopiée de `types.ts`. L'option A : générer
`api.d.ts` avec `openapi-typescript` depuis `docs/openapi.json` et faire échouer la CI de `packages/shared` à toute différence de champ, de nullabilité ou
d'énumération avec `types.ts`, les écarts acceptés devenant une liste d'exceptions courte et explicite. Prérequis : `types.ts` sur `master` (PR #15). Le workflow
`contrat-api.yml` (qui lie déjà `openapi.json` et `types.ts`) est le bon endroit. Les écarts de la checklist F1 (lignes 1 à 5) disparaissent d'abord.

### 6. Changements backend pour l'authentification mobile (PR #20)

La PR mobile propose trois changements backend **non faits** :

1. **Échange de code** : accepter `redirect=evalio://auth` pour un client mobile (aujourd'hui `400 INVALID_REDIRECT` sur un lien profond), rediriger avec un **code à usage unique**, puis
   `POST /api/auth/mobile/exchange` qui pose la session. Permettrait d'utiliser le navigateur système (`ASWebAuthenticationSession`, Custom Tabs : gestionnaire de mots de passe,
   SSO ENT déjà ouvert) et de supprimer le module natif de recopie de cookies. Sécurité à étudier : code court (60 s), lié à la session, usage unique, protection contre
   l'interception du lien profond (PKCE), limitation de débit dédiée, test d'isolation et entrée dans `CoveredRoutes`.
2. **`maximumSessions(1)`** : se connecter sur le mobile déconnecte le web, et inversement. À arbitrer : une session par client (web, mobile) plutôt qu'une seule.
3. **Session de 30 min d'inactivité sans cookie persistant** : reconnexion fréquente sur mobile. Envisager un jeton de session mobile plus long, avec révocation.

### 7. Notifications distantes (push)

Le mobile n'a que des notifications **locales** (PR #20). Une vraie notification « nouvelle note » demande : un
enregistrement de jeton d'appareil (table liée au compte, **donnée personnelle** : purge, export, rétention), un envoi côté backend à la détection d'une nouvelle note
par la synchro (`isNew`), un service de push (FCM, APNs, ou Expo Push) donc un **nouveau sous-traitant** à déclarer dans la fiche de traitement, le consentement
(`notifyOnNewGrade` existe déjà) et un contenu **sans note** dans la notification (« Une nouvelle note est disponible »). Impose de revoir la page de confidentialité.

### 8. `DELETE /api/me`

Droit à l'effacement avant la purge annuelle : supprimer le compte, la fiche, les inscriptions, notes, moyennes et réglages de l'étudiant connecté (même cascade
que la purge, réutiliser `RetentionService` plutôt qu'écrire un second chemin de suppression), journaliser dans `audit_log` sans donnée personnelle, fermer la session.
Questions : une resynchronisation recréera la fiche le lendemain tant que l'étudiant est dans ScoDoc (prévoir une liste d'opposition, ou accepter et l'expliquer) ;
confirmation par re-connexion CAS récente ; `ExportDto` d'abord proposé à l'utilisateur. À valider avec le DPO (A3). Entrée dans `CoveredRoutes`, test d'isolation, `contrat-api.md`.

### 9. CAS Single Logout éprouvé

Le code existe (`CasSingleLogoutFilter`, `CasLogoutHandler`, `CasSessionMappingStorage`, tests `SessionLifecycleIT`, `CasSessionMappingStorageTest`), mais n'a jamais tourné contre le
vrai CAS. À faire : demander à la DSI le rappel arrière (`logoutRequest` POST vers l'URL de service), vérifier la déconnexion Evalio quand l'ENT se déconnecte, et la
déconnexion ENT quand Evalio se déconnecte (le web suit `X-Cas-Logout-Url`, le mobile à confirmer). Dépend de Spring Session JDBC (point 3) pour survivre aux redémarrages.

## P3

### 10. Row Level Security (analyse de la PR #31, VEN-294)

Décision de la PR #31 : **non fait**. La migration (`enable` + `force row level security` et policies sur `grade`, `official_average`, `enrollment`, `student`,
`app_user`, `user_settings` selon `current_setting('app.student_id', true)`) est simple ; le risque est ailleurs :

- l'application se connecte avec **un seul rôle propriétaire** des tables, que RLS ne contraint pas sans `FORCE ROW LEVEL SECURITY` et sans rôle distinct pour Flyway ;
- il faudrait un `SET LOCAL app.student_id` à l'ouverture de **chaque** transaction étudiante (crochet sur le gestionnaire de transactions ou le `DataSource`), alors que
  `AccountStillValidFilter` lit `app_user` hors transaction, et que la synchro, la purge, l'admin et les tâches planifiées lisent ou écrivent **tous** les étudiants ;
- si « variable absente = tout voir », un oubli côté étudiant reste silencieusement permissif (défense en profondeur illusoire) ; si « absente = rien », un oubli casse la
  production au lieu de la protéger ;
- tous les tests d'intégration (insertions par `JdbcClient` en propriétaire) et `RetentionService` seraient à adapter.

Proposition : une issue dédiée avec **rôle applicatif non propriétaire** + **rôle de migration**, un contournement explicite (`app.bypass_rls`) réservé aux jobs, et les
tests d'isolation A contre B existants (`IsolationIT`, `AccessRulesIT`) comme filet : ils se brancheraient tels quels pour prouver la couche RLS. À planifier **après** Spring Session JDBC (migration V7).

### 11. Espace enseignant

Nouveau public, nouvelles données : promotions et groupes entiers, accès aux notes **de tous** les étudiants d'un module. Rien n'existe : ni rôle (`ROLE_TEACHER`), ni
liaison CAS/ScoDoc des enseignants, ni routes, ni test d'isolation par périmètre. Les moyennes de promo (aujourd'hui masquées sous 5) et le modèle de
rétention changent, et la responsabilité de traitement aussi : **accord de l'IUT et du DPO nouveaux**, nouvelle fiche de traitement. À cadrer comme un produit à part.

### 12. Limitation de débit durcie

Risques résiduels de la revue de sécurité ([`securite/revue-securite.md`](securite/revue-securite.md) § 6) : seaux **en mémoire par instance** (R1, résolu si Redis ou PostgreSQL
partagé, utile seulement avec plusieurs réplicas), IP comme clé derrière un NAT et IPv6 /64 (R2), requêtes refusées par l'autorisation non comptées (R3), `/login/cas` non limité (R4),
éviction par saturation (R5), journaux de refus (R8) et alerte sur `evalio_ratelimit_rejected_total`.

### 13. Écran d'administration

Historique des synchronisations, statut, audit, purge (dry-run) : tout existe en API (`/api/admin/**`), rien en interface. Utile pour les dry-runs réguliers et la page
de statut des sondes. Ajouter l'écran dans le web, derrière `ROLE_ADMIN`, avec le même client partagé.

### 14. Prometheus et Grafana

Prévu dans [`exploitation/supervision.md`](exploitation/supervision.md) § 5 : `/actuator/prometheus` est déjà exposé sur le port 8081 interne (authentification HTTP Basic). Tableaux de bord :
durée et résultats des synchros, 429 par règle, erreurs 5xx, mémoire. Pas avant que la supervision minimale (sondes, `check-host.sh`) ait prouvé son utilité.

## Autres éléments relevés par la checklist

- **Fiche de traitement** : à rédiger avec le DPO (A3), il n'en existe pas dans le dépôt.
- **Page `/confidentialite`** : voir A4 pour la liste exacte des manques ; à reporter sur la page « Protection des données » du mobile.
- **Image du proxy et workspaces npm** : adapter `frontend/Dockerfile` et `compose.prod.yaml` (F1).
- **Mobile** : tests sur appareils réels (iOS et Android), publication sur les magasins si elle est voulue (rien n'est préparé).
- **Journaux de Caddy** : l'adresse IP des visiteurs y figure ; fixer la durée et le dire à la page de confidentialité.
- **Restauration et purge** : après une restauration, relancer la purge ; à automatiser dans `restore.sh` ([`rgpd/politique-retention.md`](rgpd/politique-retention.md) § 5).
