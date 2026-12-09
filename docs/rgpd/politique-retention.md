# Politique de rétention des données (RGPD)

> **Statut** : implémentée par VEN-293 (`features/retention`). Ce document décrit ce que fait le code ; si l'un des deux
> change, l'autre doit suivre. Les points marqués ❓ sont des décisions à confirmer (voir « Questions ouvertes »).

## 1. Principe

Evalio conserve les données d'une année universitaire **un an**, puis les supprime : **chaque 20 août**, toute la donnée
de l'année universitaire close est supprimée (notes, moyennes, inscriptions, fiches étudiantes, comptes, préférences,
journaux). Le 20 août suit la fin des recours sur les notes ; il tombe avant la fin officielle de l'année (31 août) et
avant le début de la suivante (1er septembre).

- La date de purge de chaque année est stockée à sa création dans `academic_year.purge_on` (jour et mois : propriétés
  `evalio.retention.purge-day` et `purge-month`, 20 et 8 par défaut ; année : celle de fin de l'année universitaire).
  Elle n'est jamais modifiée ensuite.
- Une année est **due** quand `purge_on <= aujourd'hui` (date de Paris, `Clock` injectée). Le 20 août lui-même, elle est
  due.
- Les notes sont re-synchronisables depuis ScoDoc (source de vérité) : la purge ne détruit rien d'irremplaçable côté
  établissement ; elle limite ce qu'Evalio détient.

## 2. Ce qui est supprimé

Pour l'année `Y` de date de purge `P` :

| Donnée | Table | Quand elle disparaît |
| --- | --- | --- |
| Année universitaire | `academic_year` | Suppression directe (racine de la cascade) |
| Semestres, UE, modules, évaluations | `semester`, `ue`, `module`, `evaluation` | Cascade SQL depuis l'année |
| Coefficients et poids | `module_ue_coefficient`, `evaluation_ue_weight` | Cascade (module, UE ou évaluation supprimé) |
| Fiches étudiantes (nom, prénom, e-mail, NIP) | `student` | Cascade depuis l'année **de la fiche** (voir 2.1) |
| Inscriptions | `enrollment` | Cascade (étudiant ou semestre supprimé) |
| Notes | `grade` | Cascade (étudiant ou évaluation supprimé) |
| Moyennes officielles | `official_average` | Cascade (étudiant, semestre, UE ou module supprimé) |
| Comptes liés à un étudiant supprimé | `app_user` (`student_id`) | Cascade depuis `student` |
| Préférences | `user_settings` | Cascade depuis `app_user` |
| Comptes sans étudiant **inactifs** | `app_user` (`student_id` nul) | Suppression à part, voir 2.2 |
| Historique des synchronisations | `sync_run` | Lignes de `started_at < P` (00 h 00, Paris) |
| Journal d'audit | `audit_log` | Lignes de `at < P` (00 h 00, Paris) |

`flyway_schema_history` (historique des migrations, aucune donnée personnelle) est la seule table **non concernée**.
Le test `RetentionSchemaGuardTest` lit `information_schema.tables` et échoue si une table n'est ni purgée ni listée
comme non concernée : une table ajoutée plus tard ne peut pas échapper à la purge sans décision explicite.

### 2.1 Étudiants « à cheval » sur deux années

Une fiche `student` est rattachée à l'année de sa **première** synchronisation et n'est jamais réaffectée
(`StudentRepository.upsert`). À la purge de l'année `Y`, la fiche part avec ses inscriptions, notes et moyennes,
**y compris celles qu'elle aurait déjà dans un semestre de l'année suivante** (préinscription en août, par exemple). La
synchronisation, qui continue pour les années non purgées, recrée la fiche et ses données le jour même (7 h) sous l'année
suivante. À l'inverse, un étudiant de l'année `Y+1` inscrit à un semestre de `Y` (redoublant) reste, mais ses notes et
moyennes de ce semestre de `Y` sont supprimées.

Conséquence : le compteur de la purge compte la cascade **réelle** (union de tous les chemins), pas celle qu'on attend.

### 2.2 Comptes sans étudiant (admins, comptes jamais rattachés) ❓

Ces comptes ne sont pas rattachés à une année : la cascade ne les atteint pas. Règle retenue :

- un compte sans étudiant dont la **dernière connexion précède d'un an la date de purge** (`last_login_at < P - 1 an`)
  est supprimé avec ses préférences ;
- un admin qui se connecte au moins une fois par an garde donc son compte ; un compte inactif est recréé à la connexion
  suivante (le rôle `ADMIN` vient de `evalio.security.admin-cas-uids`, pas de la base : rien n'est perdu) ;
- un compte authentifié mais jamais rattaché (étudiant non trouvé dans ScoDoc, personnel) est supprimé après un an
  d'inactivité.

Le `cas_uid` est un identifiant personnel (pseudonyme institutionnel) : on ne le garde pas indéfiniment. Seuil d'un an
à confirmer (question 1).

### 2.3 Journaux

`sync_run` (compteurs, ids techniques) et `audit_log` (ids techniques, aucun nom, e-mail, NIP ni IP) ne contiennent pas
de donnée personnelle en clair, mais `audit_log` référence des comptes et des étudiants par identifiant : ils suivent la
même durée d'un an. La purge supprime ce qui précède la date de purge (`P`), donc le journal garde l'année en cours.
L'entrée d'audit de la purge elle-même (`PURGE`) est écrite après les suppressions et survit.

Les journaux applicatifs (fichiers, sortie standard) ne contiennent jamais de donnée personnelle (pas de nom, d'e-mail,
de NIP, de note) ; leur durée de rotation est une question d'exploitation (question 2).

## 3. Quand et comment la purge s'exécute

### 3.1 Job planifié

`RetentionJob` appelle `RetentionService.purgeAllDue()` **tous les jours à 3 h** (heure de Paris, cron
`0 0 3 * * *`, surchargeable par `evalio.retention.cron`) : il purge toute année due, et ne fait rien les autres jours.
Le jour de la purge, c'est donc à 3 h le 20 août. Pourquoi pas un cron limité au 20 août (`0 0 3 20 8 *`) ? Parce qu'une
obligation légale ne doit pas dépendre d'une seule minute de l'année : application arrêtée ou synchronisation manuelle en
cours à ce moment-là, et les données resteraient un an de plus. Le passage quotidien rattrape le lendemain.

- Désactivable par `evalio.retention.enabled=false` (profil `test`) ; **actif si la propriété manque**.
- Une transaction **par année** : l'échec d'une année l'annule seule, les autres sont purgées, l'erreur est loguée
  (type d'exception seulement) et le job réessaie le lendemain. Idempotent : une année purgée n'existe plus.
- Logs : libellé de l'année et compteurs seulement, jamais de donnée personnelle.

### 3.2 Endpoint d'administration

`POST /api/admin/retention/purge?academicYear=2026-2027&dryRun=true` (rôle `ADMIN`, jeton CSRF obligatoire).

- `dryRun` vaut **`true` par défaut** : une purge est irréversible, un oubli de paramètre ne doit rien supprimer.
  Il faut écrire `dryRun=false` pour supprimer.
- Le *dry-run* compte exactement ce qu'une vraie purge supprimerait, sans rien supprimer ; il est lui aussi journalisé.
- Réponses : `200` (compteurs), `400` (libellé mal formé), `404` (année inconnue **ou déjà purgée**), `409` (année pas
  encore close, ou synchronisation en cours pour une purge réelle).

Procédure conseillée avant le 20 août : dry-run, vérifier les compteurs, laisser le job faire. Après : consulter
`GET /api/admin/audit` (action `PURGE`) et `GET /api/admin/status` (l'année a disparu de `academicYears`).

### 3.3 Cohabitation avec la synchronisation

- La synchronisation **ignore** toute année dont la date de purge est atteinte (calculée depuis le libellé **ou**
  stockée dans `academic_year`) : elle ne réimporte jamais une année purgée, et n'écrit plus dans une année sur le point
  de l'être.
- La purge réelle **refuse** de démarrer tant qu'une synchronisation tient le verrou (`sync_run` `RUNNING` de moins de
  30 minutes) : `409 SYNC_RUNNING` pour l'endpoint, report au lendemain pour le job. Le dry-run n'est pas bloqué.
- Le planificateur Spring n'a qu'un thread : les jobs de synchro (7 h - 21 h 30) et de purge (3 h) ne se chevauchent pas.
  Seule une synchronisation manuelle (thread d'arrière-plan) peut en théorie tomber à 3 h : d'où le contrôle ci-dessus.

### 3.4 Sessions ouvertes

Les comptes supprimés ne peuvent plus rien faire : à la requête suivante, `AccountStillValidFilter` ne retrouve pas le
compte, ferme la session et répond `401`. L'étudiant se reconnecte par le CAS ; son compte est recréé et rattaché si sa
fiche existe (étudiant de l'année en cours).

## 4. Garde-fous

- **Rien n'est supprimé hors de l'année demandée** : le `delete` vise une ligne `academic_year` ; la cascade ne remonte
  jamais vers une année voisine. Les données de l'année suivante restent intactes (hors le cas 2.1).
- **Comptage avant suppression**, avec le même SQL pour le dry-run et la vraie purge. `RetentionIT` vérifie, table par
  table, que les compteurs égalent la différence réelle avant/après.
- **Une transaction** par année : tout ou rien, audit compris.
- **Verrou** `select ... for update` sur la ligne de l'année : deux purges simultanées de la même année s'attendent.
- **Audit** `PURGE` : cible `academic_year:<libellé>`, détails `{dryRun, origin (MANUAL | SCHEDULED), deleted:{table: n}}`.
  Aucune donnée personnelle.

## 5. Sauvegardes

Les sauvegardes PostgreSQL (VEN-299) sont chiffrées et conservées **30 jours**. Une donnée purgée le 20 août (3 h)
figure encore dans les sauvegardes antérieures ; celle du 20 août à 2 h a 30 jours le **19 septembre**. Les données
purgées ont donc **disparu des sauvegardes au plus tard le 19 septembre**. Pendant ce délai, une restauration
réintroduirait des données purgées : après toute restauration, relancer la purge (`purgeAllDue` est idempotent : le job
du lendemain à 3 h, ou un appel manuel) avant de rouvrir l'application. Voir question 3 pour la borne exacte de la rotation.

## 6. Exemple

```http
POST /api/admin/retention/purge?academicYear=2026-2027
X-XSRF-TOKEN: ...

200 OK
{
  "academicYear": "2026-2027",
  "dryRun": true,
  "deleted": {
    "grade": 6, "official_average": 6, "enrollment": 4, "evaluation_ue_weight": 3, "evaluation": 2,
    "module_ue_coefficient": 3, "module": 2, "ue": 2, "semester": 1, "student": 3, "user_settings": 3,
    "app_user": 1, "app_user_unlinked": 2, "academic_year": 1, "sync_run": 2, "audit_log": 2
  }
}
```

`app_user` compte les comptes liés à un étudiant supprimé ; `app_user_unlinked`, les comptes sans étudiant inactifs
(2.2) : les deux sont des lignes de `app_user`, comptées séparément. `user_settings` couvre les deux.

## 7. Questions ouvertes

1. **Comptes sans étudiant** : un an d'inactivité avant suppression (2.2) vous convient-il ? Alternatives : les garder
   tant qu'ils figurent dans `evalio.security.admin-cas-uids`, ou les supprimer à chaque purge.
2. **Journaux applicatifs** : `evalio.retention.access-log-days` (365) existe mais rien ne l'applique (les logs sortent
   sur la sortie standard). La rotation doit être réglée à l'exploitation (VEN-297 / VEN-300).
3. **Rotation des sauvegardes** : vérifier que le script de VEN-299 supprime bien les sauvegardes de **30 jours ou plus**
   (pas « plus de 30 jours »), sinon la borne du 19 septembre devient le 20.
4. **Fin des recours** : le 20 août est la date retenue par l'issue ; la confirmer avec le secrétariat pédagogique
   (une année dont les recours dureraient plus longtemps verrait ses notes disparaître trop tôt).
