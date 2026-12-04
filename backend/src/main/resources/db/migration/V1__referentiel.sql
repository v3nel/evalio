create table academic_year
(
    id         uuid primary key default gen_random_uuid(),
    label      text not null unique,
    start_date date not null,
    end_date   date not null,
    purge_on   date not null,
    constraint chk_academic_year_dates check (start_date < end_date),
    -- purge_on = 20 août de l'année de fin, qui peut précéder end_date (31 août) : on exige seulement qu'elle suive le début
    constraint chk_academic_year_purge check (purge_on > start_date)
);

create table semester
(
    id                     uuid primary key default gen_random_uuid(),
    scodoc_formsemestre_id bigint not null unique,
    academic_year_id       uuid   not null references academic_year (id) on delete cascade,
    code                   text   not null,
    label                  text   not null,
    start_date             date   not null,
    end_date               date   not null,
    dept_acronym           text   not null,
    constraint chk_semester_dates check (start_date < end_date)
);

create table ue
(
    id           uuid primary key default gen_random_uuid(),
    semester_id  uuid   not null references semester (id) on delete cascade,
    scodoc_ue_id bigint not null,
    code         text   not null,
    title        text   not null,
    ects         numeric(4, 1) check (ects >= 0),
    position     int,
    unique (semester_id, scodoc_ue_id)
);

create table module
(
    id                   uuid primary key default gen_random_uuid(),
    semester_id          uuid   not null references semester (id) on delete cascade,
    scodoc_moduleimpl_id bigint not null,
    code                 text   not null,
    title                text   not null,
    kind                 text   not null check (kind in ('RESSOURCE', 'SAE')),
    position             int,
    unique (semester_id, scodoc_moduleimpl_id)
);

create table module_ue_coefficient
(
    module_id   uuid          not null references module (id) on delete cascade,
    ue_id       uuid          not null references ue (id) on delete cascade,
    coefficient numeric(6, 2) not null check (coefficient >= 0),
    primary key (module_id, ue_id)
);

create table evaluation
(
    id                   uuid primary key default gen_random_uuid(),
    scodoc_evaluation_id bigint        not null unique,
    module_id            uuid          not null references module (id) on delete cascade,
    title                text          not null,
    type                 text          not null check (type in ('TP', 'DS', 'Projet', 'Soutenance', 'AUTRE')),
    scodoc_type          int           not null,
    eval_date            date,
    coefficient          numeric(6, 2) not null check (coefficient >= 0)
);

create table evaluation_ue_weight
(
    evaluation_id uuid          not null references evaluation (id) on delete cascade,
    ue_id         uuid          not null references ue (id) on delete cascade,
    weight        numeric(6, 2) not null check (weight >= 0),
    primary key (evaluation_id, ue_id)
);

-- Index sur les clés étrangères non couvertes par une PK/unique (jointures + cascade de purge)
create index idx_semester_academic_year_id on semester (academic_year_id);
create index idx_module_ue_coefficient_ue_id on module_ue_coefficient (ue_id);
create index idx_evaluation_module_id on evaluation (module_id);
create index idx_evaluation_ue_weight_ue_id on evaluation_ue_weight (ue_id);

comment on table academic_year is 'Année universitaire ; racine de la purge RGPD (on delete cascade) à purge_on.';
comment on table semester is 'Semestre ScoDoc (formsemestre).';
comment on table ue is 'Unité d''enseignement d''un semestre.';
comment on table module is 'Ressource ou SAÉ d''un semestre (moduleimpl ScoDoc).';
comment on table module_ue_coefficient is 'Coefficient d''un module dans une UE (BUT).';
comment on table evaluation is 'Évaluation d''un module.';
comment on table evaluation_ue_weight is 'Poids d''une évaluation vers une UE (BUT).';
