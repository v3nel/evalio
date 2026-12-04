# Base de données Evalio

PostgreSQL 17, schéma géré exclusivement par Flyway (`backend/src/main/resources/db/migration`).
Hibernate tourne en `ddl-auto: validate` : il ne crée ni ne modifie rien.

| Migration | Contenu |
| --- | --- |
| `V1__referentiel.sql` | Référentiel pédagogique synchronisé depuis ScoDoc : année, semestre, UE, module (ressource / SAÉ), coefficients, évaluations, poids par UE |
| `V2__etudiants_notes.sql` | Étudiants, inscriptions, notes, moyennes officielles ScoDoc |
| `V3__comptes.sql` | Comptes applicatifs (CAS) et préférences |
| `V4__exploitation.sql` | Historique des synchronisations ScoDoc, journal d'audit |

> **Règle d'or** : une migration appliquée n'est jamais modifiée. Toute évolution passe par une nouvelle version (`V5__…`).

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
    app_user |o--o{ sync_run : "déclenche"
    app_user |o--o{ audit_log : "acteur"
    student |o--o{ audit_log : "cible"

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
        timestamptz updated_at
    }
    official_average {
        uuid id PK
        uuid student_id FK
        uuid semester_id FK
        text scope "SEMESTER | UE | MODULE | MODULE_IN_UE"
        uuid ue_id FK "si scope UE / MODULE_IN_UE"
        uuid module_id FK "si scope MODULE / MODULE_IN_UE"
        numeric value
        numeric promo_avg
        int promo_count
        int rank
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
        uuid triggered_by FK
        text status "RUNNING | SUCCESS | PARTIAL | FAILED"
        timestamptz started_at
        timestamptz finished_at
        int students_synced
        int grades_created
        int grades_updated
        int error_count
        text error_message
    }
    audit_log {
        uuid id PK
        timestamptz occurred_at
        uuid actor_user_id FK
        text actor_role "STUDENT | ADMIN | SYSTEM"
        text action
        uuid target_student_id FK
        text request_id
        text outcome "SUCCESS | DENIED | ERROR"
    }
```

## Contraintes notables

| Table | Contrainte | Rôle |
| --- | --- | --- |
| `academic_year` | `start_date < end_date`, `purge_on >= end_date` | La purge ne peut pas précéder la fin de l'année |
| `grade` | `score` entre 0 et `max_score` ; `NOTE` ⇒ `score` non nul ; `score` non nul ⇒ `NOTE` ou `ABS` | Cohérence statut / valeur |
| `official_average` | `scope` ⇔ présence de `ue_id` / `module_id` ; unicité `nulls not distinct` | Une seule moyenne par portée |
| `app_user` | `previous_login_at <= last_login_at` (null à la 1re connexion) | Calcul des notes « nouvelles » |
| `sync_run` | index unique partiel sur `status = 'RUNNING'` | Au plus une synchronisation en cours |
| `sync_run` | `RUNNING` ⇔ `finished_at` nul ; `SCHEDULED` ⇒ `triggered_by` nul | Cohérence du cycle de vie |

## RGPD : purge annuelle

Les notes sont des données personnelles. Toute la donnée d'une année est rattachée à `academic_year`
par des `on delete cascade` : un seul `DELETE FROM academic_year WHERE purge_on <= current_date`
supprime semestres, UE, modules, évaluations, étudiants, inscriptions, notes, moyennes,
**ainsi que les comptes étudiants** (`app_user.student_id on delete cascade`) et leurs préférences.

Ce qui survit volontairement à la purge :

- les comptes **ADMIN** sans fiche étudiant ;
- `sync_run` (aucune donnée personnelle ; `triggered_by` passe à null si l'admin est supprimé) ;
- `audit_log`, dont les liens `actor_user_id` / `target_student_id` passent à null : le journal reste
  exploitable sans être rattachable à une personne. Il est purgé séparément après
  `evalio.retention.access-log-days` jours (365 par défaut).

`audit_log` et `sync_run` ne contiennent ni nom, ni e-mail, ni NIP, ni adresse IP, ni note.
