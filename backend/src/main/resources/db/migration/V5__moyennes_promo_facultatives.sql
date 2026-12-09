-- VEN-276 : la moyenne et l'effectif de la promo ne sont publiés que si le département active l'option ScoDoc
-- show_moypromo. Sans elle, le mapper ScoDoc ne transmet pas ces statistiques (null) : on ne peut ni les inventer
-- ni refuser d'enregistrer la moyenne de l'étudiant pour autant.
alter table official_average alter column promo_avg drop not null;
alter table official_average alter column promo_count drop not null;

comment on column official_average.promo_avg is 'Moyenne de la promo ; null si ScoDoc ne la publie pas (option show_moypromo).';
comment on column official_average.promo_count is 'Effectif de la promo ; null si ScoDoc ne le publie pas (option show_moypromo).';
comment on column official_average.rank is 'Rang de l''étudiant ; null si ScoDoc ne le publie pas (options show_rangs, show_ue_rangs, show_mod_rangs).';
