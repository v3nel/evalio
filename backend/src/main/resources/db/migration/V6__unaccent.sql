-- VEN-290 : recherche insensible aux accents (GET /api/me/search) via unaccent().
-- Extension « trusted » depuis PostgreSQL 13 : le propriétaire de la base suffit, pas besoin d'être superutilisateur
-- (en prod, POSTGRES_USER de l'image postgres:17 est de toute façon superutilisateur).
-- unaccent() est STABLE et non IMMUTABLE : pas d'index d'expression direct, inutile avec quelques dizaines de lignes
-- par semestre.
create extension if not exists unaccent;
