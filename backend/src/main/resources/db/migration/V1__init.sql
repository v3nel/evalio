-- =====================================================================
-- V1__init.sql : schéma initial Evalio (PostgreSQL 17)
-- =====================================================================

-- ===== Utilisateurs & rôles ==========================================

CREATE TABLE utilisateur (
    id                 BIGSERIAL    PRIMARY KEY,
    cas_uid            VARCHAR(100) NOT NULL UNIQUE,
    email              VARCHAR(255) NOT NULL UNIQUE,
    nom                VARCHAR(100) NOT NULL,
    prenom             VARCHAR(100) NOT NULL,
    role               VARCHAR(20)  NOT NULL CHECK (role IN ('ETUDIANT', 'ENSEIGNANT', 'ADMIN')),
    actif              BOOLEAN      NOT NULL DEFAULT true,
    derniere_connexion TIMESTAMPTZ,
    created_at         TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE  utilisateur         IS 'Compte commun (CAS). Rôles : ETUDIANT, ENSEIGNANT, ADMIN.';
COMMENT ON COLUMN utilisateur.cas_uid IS 'identifiant renvoyé par le CAS';

CREATE TABLE departement (
    id      BIGSERIAL    PRIMARY KEY,
    code    VARCHAR(20)  NOT NULL UNIQUE,
    libelle VARCHAR(255) NOT NULL
);
COMMENT ON COLUMN departement.code IS 'ex : INFO';

-- Profil 1-1 : supprimé avec le compte (bloqué s'il a encore des notes, cf. RESTRICT plus bas)
CREATE TABLE etudiant (
    utilisateur_id BIGINT      PRIMARY KEY REFERENCES utilisateur (id) ON DELETE CASCADE,
    num_etudiant   VARCHAR(20) NOT NULL UNIQUE,
    delegue        BOOLEAN     NOT NULL DEFAULT false
);
COMMENT ON TABLE etudiant IS 'Profil étudiant, en relation 1-1 avec utilisateur.';

CREATE TABLE enseignant (
    utilisateur_id BIGINT PRIMARY KEY REFERENCES utilisateur (id) ON DELETE CASCADE,
    departement_id BIGINT REFERENCES departement (id) ON DELETE SET NULL
);
COMMENT ON TABLE enseignant IS 'Profil enseignant, en relation 1-1 avec utilisateur.';
CREATE INDEX idx_enseignant_departement ON enseignant (departement_id);

-- ===== Structure pédagogique =========================================

CREATE TABLE annee_universitaire (
    id         BIGSERIAL  PRIMARY KEY,
    libelle    VARCHAR(9) NOT NULL UNIQUE,
    date_debut DATE       NOT NULL,
    date_fin   DATE       NOT NULL,
    courante   BOOLEAN    NOT NULL DEFAULT false,
    CHECK (date_fin > date_debut)
);
COMMENT ON TABLE  annee_universitaire         IS 'Sépare les données d''une année à l''autre.';
COMMENT ON COLUMN annee_universitaire.libelle IS 'ex : 2026-2027';
-- Une seule année courante à la fois
CREATE UNIQUE INDEX uq_annee_courante ON annee_universitaire (courante) WHERE courante;

CREATE TABLE semestre (
    id                     BIGSERIAL   PRIMARY KEY,
    departement_id         BIGINT      NOT NULL REFERENCES departement (id) ON DELETE RESTRICT,
    annee_universitaire_id BIGINT      NOT NULL REFERENCES annee_universitaire (id) ON DELETE RESTRICT,
    numero                 SMALLINT    NOT NULL CHECK (numero BETWEEN 1 AND 6),
    parcours               VARCHAR(50),
    -- NULLS NOT DISTINCT : deux S1 avec parcours NULL sont bien considérés comme des doublons
    CONSTRAINT uq_semestre UNIQUE NULLS NOT DISTINCT (departement_id, annee_universitaire_id, numero, parcours)
);
COMMENT ON COLUMN semestre.parcours IS 'null en S1/S2, ex : A, B en S3+';
CREATE INDEX idx_semestre_annee ON semestre (annee_universitaire_id);

CREATE TABLE groupe (
    id               BIGSERIAL   PRIMARY KEY,
    semestre_id      BIGINT      NOT NULL REFERENCES semestre (id) ON DELETE RESTRICT,
    nom              VARCHAR(20) NOT NULL,
    groupe_parent_id BIGINT      REFERENCES groupe (id) ON DELETE RESTRICT,
    CONSTRAINT uq_groupe_semestre_nom UNIQUE (semestre_id, nom),
    CHECK (groupe_parent_id IS DISTINCT FROM id)
);
COMMENT ON COLUMN groupe.groupe_parent_id IS 'pour les sous-groupes TP';
CREATE INDEX idx_groupe_parent ON groupe (groupe_parent_id);

CREATE TABLE inscription (
    id          BIGSERIAL   PRIMARY KEY,
    etudiant_id BIGINT      NOT NULL REFERENCES etudiant (utilisateur_id) ON DELETE RESTRICT,
    groupe_id   BIGINT      NOT NULL REFERENCES groupe (id) ON DELETE RESTRICT,
    statut      VARCHAR(20) NOT NULL DEFAULT 'INSCRIT' CHECK (statut IN ('INSCRIT', 'DEMISSION', 'DEFAILLANT')),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_inscription_etudiant_groupe UNIQUE (etudiant_id, groupe_id)
);
COMMENT ON TABLE inscription IS 'Un étudiant change de groupe selon l''année / le semestre.';
CREATE INDEX idx_inscription_groupe ON inscription (groupe_id);

CREATE TABLE ue (
    id          BIGSERIAL    PRIMARY KEY,
    semestre_id BIGINT       NOT NULL REFERENCES semestre (id) ON DELETE RESTRICT,
    code        VARCHAR(20)  NOT NULL,
    libelle     VARCHAR(255) NOT NULL,
    ects        DECIMAL(4,1) CHECK (ects >= 0),
    CONSTRAINT uq_ue_semestre_code UNIQUE (semestre_id, code)
);
COMMENT ON COLUMN ue.code IS 'ex : UE4.1';

CREATE TABLE ressource (
    id          BIGSERIAL    PRIMARY KEY,
    semestre_id BIGINT       NOT NULL REFERENCES semestre (id) ON DELETE RESTRICT,
    code        VARCHAR(20)  NOT NULL,
    libelle     VARCHAR(255) NOT NULL,
    type        VARCHAR(10)  NOT NULL CHECK (type IN ('RESSOURCE', 'SAE', 'PORTFOLIO')),
    CONSTRAINT uq_ressource_semestre_code UNIQUE (semestre_id, code)
);
COMMENT ON COLUMN ressource.code IS 'ex : R4.01, SAE4.01';

CREATE TABLE coefficient_ue (
    ue_id        BIGINT       NOT NULL REFERENCES ue (id) ON DELETE RESTRICT,
    ressource_id BIGINT       NOT NULL REFERENCES ressource (id) ON DELETE RESTRICT,
    coefficient  DECIMAL(5,2) NOT NULL CHECK (coefficient > 0),
    PRIMARY KEY (ue_id, ressource_id)
);
COMMENT ON TABLE coefficient_ue IS 'Une ressource compte dans plusieurs UE, avec un coefficient différent.';
-- La PK couvre ue_id en premier ; index séparé pour chercher par ressource
CREATE INDEX idx_coefficient_ue_ressource ON coefficient_ue (ressource_id);

CREATE TABLE enseignement (
    enseignant_id BIGINT  NOT NULL REFERENCES enseignant (utilisateur_id) ON DELETE CASCADE,
    ressource_id  BIGINT  NOT NULL REFERENCES ressource (id) ON DELETE RESTRICT,
    responsable   BOOLEAN NOT NULL DEFAULT false,
    PRIMARY KEY (enseignant_id, ressource_id)
);
COMMENT ON TABLE enseignement IS 'Un prof peut intervenir dans plusieurs ressources, et inversement.';
CREATE INDEX idx_enseignement_ressource ON enseignement (ressource_id);

-- ===== Notes =========================================================

CREATE TABLE evaluation (
    id           BIGSERIAL    PRIMARY KEY,
    ressource_id BIGINT       NOT NULL REFERENCES ressource (id) ON DELETE RESTRICT,
    createur_id  BIGINT       REFERENCES utilisateur (id) ON DELETE SET NULL,
    libelle      VARCHAR(255) NOT NULL,
    type         VARCHAR(20),
    coefficient  DECIMAL(5,2) NOT NULL DEFAULT 1  CHECK (coefficient > 0),
    note_max     DECIMAL(5,2) NOT NULL DEFAULT 20 CHECK (note_max > 0),
    date_eval    DATE,
    publiee      BOOLEAN      NOT NULL DEFAULT false,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON COLUMN evaluation.type    IS 'DS, TP, PROJET, ORAL...';
COMMENT ON COLUMN evaluation.publiee IS 'visible par les étudiants ?';
CREATE INDEX idx_evaluation_ressource ON evaluation (ressource_id);
CREATE INDEX idx_evaluation_createur  ON evaluation (createur_id);

CREATE TABLE note (
    id            BIGSERIAL    PRIMARY KEY,
    etudiant_id   BIGINT       NOT NULL REFERENCES etudiant (utilisateur_id) ON DELETE RESTRICT,
    evaluation_id BIGINT       NOT NULL REFERENCES evaluation (id) ON DELETE RESTRICT,
    valeur        DECIMAL(5,2) CHECK (valeur >= 0),
    statut        VARCHAR(10)  NOT NULL DEFAULT 'NOTE' CHECK (statut IN ('NOTE', 'ABS', 'ABJ', 'DISP')),
    commentaire   TEXT,
    saisie_par    BIGINT       REFERENCES utilisateur (id) ON DELETE SET NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uq_note_etudiant_evaluation UNIQUE (etudiant_id, evaluation_id),
    -- Une absence ou une dispense n'a pas de valeur
    CONSTRAINT ck_note_valeur_statut CHECK (statut = 'NOTE' OR valeur IS NULL)
);
COMMENT ON TABLE  note        IS 'Les moyennes ne sont pas stockées : elles se calculent à partir des notes et des coefficients.';
COMMENT ON COLUMN note.valeur IS 'null = pas de note';
-- (etudiant_id, evaluation_id) est déjà indexé par la contrainte UNIQUE
CREATE INDEX idx_note_evaluation ON note (evaluation_id);
CREATE INDEX idx_note_saisie_par ON note (saisie_par);

CREATE TABLE note_historique (
    id              BIGSERIAL    PRIMARY KEY,
    note_id         BIGINT       NOT NULL REFERENCES note (id) ON DELETE RESTRICT,
    ancienne_valeur DECIMAL(5,2),
    nouvelle_valeur DECIMAL(5,2),
    ancien_statut   VARCHAR(10),
    nouveau_statut  VARCHAR(10),
    modifie_par     BIGINT       REFERENCES utilisateur (id) ON DELETE SET NULL,
    modifie_le      TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE note_historique IS 'Historique : qui a changé quelle note, et quand.';
CREATE INDEX idx_note_historique_note ON note_historique (note_id, modifie_le);

-- ===== RGPD & sécurité ===============================================

CREATE TABLE consentement (
    id             BIGSERIAL   PRIMARY KEY,
    utilisateur_id BIGINT      NOT NULL REFERENCES utilisateur (id) ON DELETE CASCADE,
    version_cgu    VARCHAR(20) NOT NULL,
    accepte_le     TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_consentement_utilisateur_version UNIQUE (utilisateur_id, version_cgu)
);

CREATE TABLE journal_acces (
    id             BIGSERIAL    PRIMARY KEY,
    utilisateur_id BIGINT       REFERENCES utilisateur (id) ON DELETE SET NULL,
    action         VARCHAR(50)  NOT NULL,
    cible          VARCHAR(100),
    adresse_ip     INET,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE  journal_acces        IS 'Qui a consulté ou exporté quoi. À purger régulièrement.';
COMMENT ON COLUMN journal_acces.action IS 'LOGIN, CONSULT_NOTES, EXPORT...';
CREATE INDEX idx_journal_acces_utilisateur_date ON journal_acces (utilisateur_id, created_at);
-- Pour la purge par date
CREATE INDEX idx_journal_acces_date ON journal_acces (created_at);

-- ===== Triggers ======================================================

-- updated_at mis à jour automatiquement à chaque UPDATE
CREATE FUNCTION set_updated_at() RETURNS trigger AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_utilisateur_updated_at
    BEFORE UPDATE ON utilisateur
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

CREATE TRIGGER trg_note_updated_at
    BEFORE UPDATE ON note
    FOR EACH ROW EXECUTE FUNCTION set_updated_at();

-- valeur <= note_max de l'évaluation (contrainte sur deux tables, impossible en CHECK)
CREATE FUNCTION check_note_max() RETURNS trigger AS $$
DECLARE
    max_autorise DECIMAL(5,2);
BEGIN
    IF NEW.valeur IS NULL THEN
        RETURN NEW;
    END IF;
    SELECT note_max INTO max_autorise FROM evaluation WHERE id = NEW.evaluation_id;
    IF NEW.valeur > max_autorise THEN
        RAISE EXCEPTION 'Note % supérieure au maximum % de l''évaluation %',
            NEW.valeur, max_autorise, NEW.evaluation_id
            USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_note_check_max
    BEFORE INSERT OR UPDATE OF valeur, evaluation_id ON note
    FOR EACH ROW EXECUTE FUNCTION check_note_max();
