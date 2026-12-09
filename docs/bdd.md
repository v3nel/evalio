# Base de données Evalio

PostgreSQL 17, schéma géré exclusivement par Flyway (`backend/src/main/resources/db/migration`).
Hibernate tourne en `ddl-auto: validate` : il ne crée ni ne modifie rien.

| Migration | Contenu |
| --- | --- |
| `V1__referentiel.sql` | Référentiel pédagogique synchronisé depuis ScoDoc : année, semestre, UE, module (ressource / SAÉ), coefficients, évaluations, poids par UE |
| `V2__etudiants_notes.sql` | Étudiants, inscriptions, notes, moyennes officielles ScoDoc |
| `V3__comptes.sql` | Comptes applicatifs (CAS) et préférences |
| `V4__exploitation.sql` | Historique des synchronisations ScoDoc, journal d'audit |
| `V5__moyennes_promo_facultatives.sql` | `official_average.promo_avg` / `promo_count` deviennent facultatifs : ScoDoc ne les publie que si l'option `show_moypromo` est active (VEN-276) |

> **Règle d'or** : une migration appliquée n'est jamais modifiée. Toute évolution passe par une nouvelle version (`V6__…`).

## Conventions

- Clés primaires `uuid` générées par `gen_random_uuid()` ; les identifiants ScoDoc sont conservés à part en `bigint` (`scodoc_*_id`) avec une contrainte d'unicité.
- Noms de tables et colonnes en anglais, `snake_case`, au singulier.
- Énumérations en `text` + contrainte `check` (lisibles en SQL, mappées en `@Enumerated(STRING)`).
- Toute clé étrangère est indexée (vérifié par `SchemaMigrationTest.everyForeignKeyIsIndexed`).
- Horodatages en `timestamptz`.

## Diagramme

```mermaid
erDiagram
    academic_year ||--o{ semester : "contient"
    academic_year ||--o{ student : "contient"
    semester ||--o{ ue : "contient"
    semester ||--o{ module : "contient"
    module ||--o{ module_ue_coefficient : ""
    ue ||--o{ module_ue_coefficient : ""
    module ||--o{ evaluation : "contient"
    evaluation ||--o{ evaluation_ue_weight : ""
    ue ||--o{ evaluation_ue_weight : ""
    student ||--o{ enrollment : ""
    semester ||--o{ enrollment : ""
    student ||--o{ grade : "obtient"
    evaluation ||--o{ grade : ""
    student ||--o{ official_average : ""
    semester ||--o{ official_average : ""
    ue |o--o{ official_average : ""
    module |o--o{ official_average : ""
    student |o--o| app_user : "compte CAS"
    app_user ||--o| user_settings : ""
    app_user |o--o{ audit_log : "acteur"

    academic_year {
        uuid id PK
        text label UK "ex. 2026-2027"
        date start_date
        date end_date
        date purge_on "date de purge RGPD"
    }
    semester {
        uuid id PK
        bigint scodoc_formsemestre_id UK
        uuid academic_year_id FK
        text code
        text label
        date start_date
        date end_date
        text dept_acronym
    }
    ue {
        uuid id PK
        uuid semester_id FK
        bigint scodoc_ue_id "unique par semestre"
        text code
        text title
        numeric ects
        int position
    }
    module {
        uuid id PK
        uuid semester_id FK
        bigint scodoc_moduleimpl_id "unique par semestre"
        text code
        text title
        text kind "RESSOURCE | SAE"
        int position
    }
    module_ue_coefficient {
        uuid module_id PK, FK
        uuid ue_id PK, FK
        numeric coefficient
    }
    evaluation {
        uuid id PK
        bigint scodoc_evaluation_id UK
        uuid module_id FK
        text title
        text type "TP | DS | Projet | Soutenance | AUTRE"
        int scodoc_type
        date eval_date
        numeric coefficient
    }
    evaluation_ue_weight {
        uuid evaluation_id PK, FK
        uuid ue_id PK, FK
        numeric weight
    }
    student {
        uuid id PK
        bigint scodoc_etudid UK
        text nip
        text email
        text first_name
        text last_name
        uuid academic_year_id FK
        timestamptz last_synced_at
    }
    enrollment {
        uuid student_id PK, FK
        uuid semester_id PK, FK
        text group_label
        text state "I | D | DEF"
    }
    grade {
        uuid student_id PK, FK
        uuid evaluation_id PK, FK
        text status "NOTE | ABS | ABJ | DISP | ATT"
        numeric score "null sauf NOTE / ABS"
        numeric max_score
        timestamptz first_seen_at
        timestamptz updated_at "modifié seulement si la note change"
    }
    official_average {
        uuid id PK
        uuid student_id FK
        uuid semester_id FK
        text scope "SEMESTER | UE | MODULE | MODULE_IN_UE"
        uuid ue_id FK "si scope UE / MODULE_IN_UE"
        uuid module_id FK "si scope MODULE / MODULE_IN_UE"
        numeric value
        numeric promo_avg "null si show_moypromo faux (V5)"
        int promo_count "null si show_moypromo faux (V5)"
        int rank "null si rang non publié"
    }
    app_user {
        uuid id PK
        text cas_uid UK
        uuid student_id FK, UK "null pour un admin"
        text role "STUDENT | ADMIN"
        timestamptz created_at
        timestamptz last_login_at
        timestamptz previous_login_at
    }
    user_settings {
        uuid user_id PK, FK
        text theme "light | dark | system"
        boolean notify_on_new_grade "opt-in, false par défaut"
    }
    sync_run {
        uuid id PK
        text trigger "SCHEDULED | MANUAL"
        text triggered_by "identifiant pseudonymisé"
        text status "RUNNING | SUCCESS | PARTIAL | FAILED"
        timestamptz started_at
        timestamptz finished_at
        int students
        int grades_upserted
        int errors
        text error_summary "ids techniques seulement"
    }
    audit_log {
        uuid id PK
        timestamptz at
        uuid actor_user_id FK
        text action
        text target "ex. academic_year:2026-2027"
        jsonb details "sans PII"
    }
```

## Contraintes notables

| Table | Contrainte | Rôle |
| --- | --- | --- |
| `academic_year` | `start_date < end_date`, `purge_on > start_date` | Dates cohérentes ; `purge_on` (20 août) peut précéder un `end_date` au 31 août |
| `grade` | `score` entre 0 et `max_score` ; `NOTE` ⇒ `score` non nul ; `score` non nul ⇒ `NOTE` ou `ABS` | Cohérence statut / valeur |
| `official_average` | `scope` ⇔ présence de `ue_id` / `module_id` ; unicité `nulls not distinct` | Une seule moyenne par portée |
| `app_user` | `previous_login_at <= last_login_at` (null à la 1re connexion) | Calcul des notes « nouvelles » |
| `sync_run` | index unique partiel sur `status = 'RUNNING'` | Au plus une synchronisation en cours |
| `sync_run` | `RUNNING` ⇔ `finished_at` nul | Cohérence du cycle de vie |

## RGPD : purge annuelle

Les notes sont des données personnelles. Toute la donnée d'une année est rattachée à `academic_year`
par des `on delete cascade` : un seul `DELETE FROM academic_year WHERE purge_on <= current_date`
supprime semestres, UE, modules, évaluations, étudiants, inscriptions, notes, moyennes,
**ainsi que les comptes étudiants** (`app_user.student_id on delete cascade`) et leurs préférences.

Le `DELETE` sur `academic_year` ne touche pas :

- les comptes **sans fiche étudiant** (ADMIN, comptes jamais rattachés) ;
- `sync_run`, qui ne contient aucune donnée personnelle ;
- `audit_log`, dont `actor_user_id` passe à null quand le compte est supprimé (`on delete set null`).

`RetentionService` (VEN-293, `features/retention`) fait le reste dans la même transaction : il supprime les comptes sans
étudiant inactifs depuis plus d'un an, et les `sync_run` et `audit_log` antérieurs à la date de purge. Les deux tables
ne contiennent ni nom, ni e-mail, ni NIP, ni adresse IP, ni note : `triggered_by`, `target` et `details` ne portent que
des identifiants techniques. Détail, garde-fous et sauvegardes : [politique de rétention](rgpd/politique-retention.md).

Toute nouvelle table doit être purgée ou déclarée « non concernée » (`RetentionRepository`) : `RetentionSchemaGuardTest`
échoue sinon.
