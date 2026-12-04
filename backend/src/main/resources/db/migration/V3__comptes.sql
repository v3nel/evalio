-- Comptes applicatifs (authentification CAS) et préférences utilisateur.
-- Un compte STUDENT est rattaché à sa fiche student : la purge annuelle (cascade depuis academic_year)
-- supprime donc aussi le compte et ses préférences ; il est recréé à la connexion CAS suivante.
-- Un compte ADMIN n'a pas forcément de fiche student et survit à la purge.
create table app_user
(
    id                uuid primary key     default gen_random_uuid(),
    cas_uid           text        not null unique,
    student_id        uuid unique references student (id) on delete cascade,
    role              text        not null check (role in ('STUDENT', 'ADMIN')),
    created_at        timestamptz not null default now(),
    last_login_at     timestamptz not null,
    -- null à la première connexion : sert à calculer les notes « nouvelles depuis ta dernière visite »
    previous_login_at timestamptz,
    constraint chk_app_user_login_order check (previous_login_at is null or previous_login_at <= last_login_at)
);

create table user_settings
(
    user_id             uuid primary key references app_user (id) on delete cascade,
    theme               text    not null default 'system' check (theme in ('light', 'dark', 'system')),
    -- opt-in (RGPD) : aucune notification sans consentement explicite
    notify_on_new_grade boolean not null default false
);

comment on table app_user is 'Compte applicatif issu du CAS (nommé app_user car user est réservé en PostgreSQL).';
comment on table user_settings is 'Préférences d''affichage et de notification d''un compte.';
