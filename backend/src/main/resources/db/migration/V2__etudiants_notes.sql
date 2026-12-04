create table student
(
    id               uuid primary key default gen_random_uuid(),
    scodoc_etudid    bigint      not null unique,
    nip              text        not null,
    email            text        not null,
    first_name       text        not null,
    last_name        text        not null,
    academic_year_id uuid        not null references academic_year (id) on delete cascade,
    last_synced_at   timestamptz not null
);

create table enrollment
(
    student_id  uuid not null references student (id) on delete cascade,
    semester_id uuid not null references semester (id) on delete cascade,
    group_label text not null,
    state       text not null check (state in ('I', 'D', 'DEF')),
    primary key (student_id, semester_id)
);

create table grade
(
    student_id    uuid          not null references student (id) on delete cascade,
    evaluation_id uuid          not null references evaluation (id) on delete cascade,
    status        text          not null check (status in ('NOTE', 'ABS', 'ABJ', 'DISP', 'ATT')),
    score         numeric(5, 2),
    max_score     numeric(5, 2) not null default 20 check (max_score > 0),
    first_seen_at timestamptz   not null,
    updated_at    timestamptz   not null,
    primary key (student_id, evaluation_id),
    constraint chk_score_status check (score is null or status in ('NOTE', 'ABS')),
    constraint chk_valid_score check (0 <= score and score <= max_score),
    constraint chk_note_has_score check (status <> 'NOTE' or score is not null),
    constraint chk_grade_updated_after_seen check (updated_at >= first_seen_at)
);

create table official_average
(
    id          uuid primary key default gen_random_uuid(),
    student_id  uuid          not null references student (id) on delete cascade,
    semester_id uuid          not null references semester (id) on delete cascade,
    scope       text          not null check (scope in ('SEMESTER', 'UE', 'MODULE', 'MODULE_IN_UE')),
    ue_id       uuid references ue (id) on delete cascade,
    module_id   uuid references module (id) on delete cascade,
    value       numeric(5, 2) not null,
    promo_avg   numeric(5, 2) not null,
    promo_count int           not null check (promo_count >= 0),
    rank        int check (rank >= 1),
    constraint chk_scope_ue check (
        (scope in ('UE', 'MODULE_IN_UE')) = (ue_id is not null)
        ),
    constraint chk_scope_module check (
        (scope in ('MODULE', 'MODULE_IN_UE')) = (module_id is not null)
        ),
    -- une seule moyenne officielle par (étudiant, semestre, portée, UE, module) ; NULL comparés comme égaux
    constraint uq_official_average unique nulls not distinct (student_id, semester_id, scope, ue_id, module_id)
);

create index idx_enrollment_semester_id on enrollment (semester_id);
create index idx_official_average_student_id_semester_id on official_average (student_id, semester_id);
create index idx_student_academic_year_id on student (academic_year_id);
create index idx_grade_evaluation_id on grade (evaluation_id);
create index idx_official_average_semester_id on official_average (semester_id);
create index idx_official_average_ue_id on official_average (ue_id);
create index idx_official_average_module_id on official_average (module_id);

comment on table student is 'Étudiant synchronisé depuis ScoDoc : identité minimale (RGPD), rien d''autre du bulletin.';
comment on table enrollment is 'Inscription d''un étudiant à un semestre (I inscrit, D démission, DEF défaillant).';
comment on table grade is 'Note d''un étudiant à une évaluation. score null sauf pour NOTE et ABS.';
comment on table official_average is 'Moyennes officielles ScoDoc (semestre, UE, module) avec statistiques de promo.';
