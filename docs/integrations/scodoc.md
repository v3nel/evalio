# Intégration ScoDoc : correspondance des données

> **Statut : à valider par le secrétariat pédagogique** (issue 01). Toute décision marquée ❓ attend une confirmation.

Evalio lit ScoDoc 9 en lecture seule (`ScoDocClient`, API départementale `{base}/ScoDoc/{dept}/api`) et traduit
le JSON en objets du domaine (`features/sync/source`) dans `ScoDocMapper`, du Java pur testé par `ScoDocMapperTest`.
`ScoDocGradesSource` (actif si `evalio.grades-source=scodoc`, c'est-à-dire en prod) enchaîne les deux.

Règles transverses :

- les nombres ScoDoc (`"14.50"`, `"08.99"`, `"01.00"`, poids, coefficients) sont lus en `BigDecimal`, **jamais** en `double` ;
- les clés des maps ScoDoc (`"R101"`, `"RT1.1"`) sont des **codes** (affichage, renvois entre objets) ; les ids numériques (`id`) servent aux upserts ;
- aucune donnée personnelle dans les logs : ni NIP, ni nom, ni email, ni valeur de note ; seulement des ids techniques ScoDoc (etudid, formsemestre_id, evaluation_id) et des codes de statut.

## 1. Statuts de note (évaluation)

Source : `ressources|saes.<module>.evaluations[].note.value` du bulletin. Le bulletin BUT ramène les notes sur 20 : `maxScore = 20`.

| Valeur ScoDoc | Statut Evalio | `score` | Commentaire |
| --- | --- | --- | --- |
| `"14.50"`, `"08.99"` | `NOTE` | 14.50, 8.99 | nombre décimal dans [0, 20] |
| `"0.00"` / `"00.00"` | `NOTE` | 0 | une vraie note, différente d'`ABS` à l'affichage même si elle compte pareil |
| `"ABS"` | `ABS` | `null` | absence injustifiée, **comptée 0** dans les calculs |
| `"EXC"` | `ABJ` | `null` | note neutralisée (« excusé ») : absence justifiée, ne compte pas |
| `"ATT"` | `ATT` | `null` | note en attente |
| `"~"` ou vide, évaluation **sans date, aujourd'hui ou à venir** | `ATT` | `null` | pas encore de note |
| `"~"` ou vide, évaluation **passée** | *(pas de ligne `grade`)* | | aucune note saisie : rien n'est affiché ❓ |
| nombre hors de [0, 20] | `ATT` | `null` | log `WARN` sans la valeur ❓ |
| tout autre code (`"XYZ"`) | `ATT` | `null` | log `WARN` avec le code (lettres seules), jamais la valeur |

- La casse est ignorée (`"abs"` = `"ABS"`), les espaces autour aussi.
- ❓ **`DISP` (dispense)** : aucun code de note ScoDoc connu ne correspond à une dispense ; le mapper ne produit donc jamais `DISP`. Les dispenses d'UE ScoDoc (`dispense_ues`) ne passent pas par les notes d'évaluation. À confirmer avec le secrétariat : existe-t-il un code ou une pratique locale (ex. note neutralisée `EXC` saisie pour une dispense) ?
- ❓ `"EXC"` → `ABJ` suit la consigne de l'issue 10 ; si le secrétariat utilise aussi `EXC` pour des dispenses, il faudra distinguer les deux.

## 2. Types d'évaluation

`evaluations[].description` → `EvaluationType`, mots entiers, casse ignorée, numéro accepté (`TP2`, `DS1`) ; le premier trouvé
**dans cet ordre** l'emporte :

| Ordre | Mot-clé | Type |
| --- | --- | --- |
| 1 | `soutenance(s)` | `SOUTENANCE` (« Soutenance de projet » est une soutenance) |
| 2 | `projet(s)` | `PROJET` |
| 3 | `DS` | `DS` |
| 4 | `TP(s)` | `TP` |
| - | rien | `AUTRE` |

`evaluations[].evaluation_type` (0 normale, 1 rattrapage, 2 session 2, 3 bonus) est conservé tel quel dans
`SourceEvaluation.sourceType` → colonne `evaluation.scodoc_type`.

## 3. Semestre

| ScoDoc (`/formsemestres_courants`) | Evalio (`SourceSemester`) |
| --- | --- |
| `id` | `externalId` → `semester.scodoc_formsemestre_id` |
| `semestre_id` = 3 | `code` = `S3`, `label` = `Semestre 3` |
| `annee_scolaire` = 2026 | `academicYear` = `2026-2027` (sinon déduite de `date_debut_iso` : rentrée en août) |
| `date_debut_iso`, `date_fin_iso` | `startDate`, `endDate` (obligatoires : un formsemestre sans dates est ignoré avec un log) |
| `departement.acronym` | `deptAcronym` (à défaut : `evalio.scodoc.dept`, l'API étant départementale) |

## 4. Programme : UE, modules, coefficients et poids

Le programme ScoDoc (`/formsemestre/{id}/programme`) ne contient pas les évaluations : elles sont lues dans **un bulletin
publié** du semestre (`ScoDocGradesSource` essaie les 3 premiers inscrits).

| ScoDoc | Evalio | Remarque |
| --- | --- | --- |
| `ues[].id`, `acronyme`, `titre`, `ects` | `SourceUe` (`externalId`, `code`, `title`, `ects`), `position` = ordre ScoDoc | les UE de type 1 (« sport et culture », bonus) sont ignorées ❓ |
| `ressources[]`, `saes[]` (moduleimpl) | `SourceModule` (`externalId` = id du moduleimpl, `code` = `module.code`, `kind` RESSOURCE / SAE) | `position` = ressources puis SAÉ, dans l'ordre ScoDoc |
| bulletin `ues[UE].ressources[M].coef`, `ues[UE].saes[M].coef` | `SourceModule.coefficientByUeCode[UE]` | coefficient du **module dans l'UE** ; complète `module.ue_coefs` du programme, le bulletin fait foi ; un coefficient nul n'est pas repris |
| bulletin `evaluations[].coef` (`"01.00"`) | `SourceEvaluation.coefficient` | coefficient de l'**évaluation dans le module** (à ne pas confondre avec le précédent) |
| bulletin `evaluations[].poids` | `SourceEvaluation.weightByUeCode` | poids BUT par UE ; **les poids 0 sont conservés** (ils excluent explicitement l'évaluation de l'UE) |
| bulletin `evaluations[].description` | `title` | vide → « Évaluation {code module} » |
| bulletin `evaluations[].date` | `date` | `2022-01-15`, date-heure ISO (jour local ScoDoc) ou `15/01/2022` ; illisible → `null` |

## 5. Bulletin et moyennes officielles

| ScoDoc | Portée Evalio | Statistiques de promo | Rang |
| --- | --- | --- | --- |
| `publie == false` | bulletin vide (`published = false`, ni notes ni moyennes) | | |
| `semestre.notes.value` | `SEMESTER` (pas repris si `block_moyenne_generale`) | `notes.moy`, `notes.total` sinon `semestre.rang.total` | `semestre.rang.value` si `show_rangs` |
| `ues[UE].moyenne.value` | `UE` | `moyenne.moy`, `moyenne.total` | `moyenne.rang` si `show_ue_rangs` |
| `ues[UE].ressources\|saes[M].moyenne` | `MODULE_IN_UE` | aucune (ScoDoc n'en donne pas) | aucun |
| `ressources\|saes[M].moyenne.value` (souvent vide) | `MODULE` | `moyenne.moy`, `moyenne.total` | `moyenne.rang` si `show_mod_rangs` |

- `promoAvg` / `promoCount` ne sont renseignés **que si `options.show_moypromo` est vrai**, sinon `null` : la migration
  `V5__moyennes_promo_facultatives.sql` rend les colonnes `official_average.promo_avg` / `promo_count` facultatives.
- Le rang `"3 ex"` (ex æquo) est lu comme 3.
- Une moyenne non numérique (`"~"`) n'est pas reprise. Les UE de type 1 (sport) sont ignorées.

## 6. Étudiant (liste blanche RGPD)

Seuls sortent du mapper : `etudid`, `code_nip`, `email`, `prenom`, `nom` et le groupe (test
`noFieldOutsideTheWhitelistLeavesTheMapper`). Rien d'autre du bulletin (date de naissance, INE, adresse, civilité...).

| ScoDoc | Evalio (`SourceStudent`) | Normalisation |
| --- | --- | --- |
| `id` (etudid) | `externalId` | |
| `code_nip` | `nip` | espaces retirés ; un étudiant sans NIP est ignoré (impossible à relier à un compte CAS) |
| bulletin `etudiant.email` | `email` | minuscules ; absent → chaîne vide ❓ (la liste des inscrits ne contient pas l'email) |
| `prenom`, `nom` | `firstName`, `lastName` | « MARTIN » → « Martin », « jean-pierre » → « Jean-Pierre », « D'ALEMBERT » → « D'Alembert » |
| `groups[]` de la liste des inscrits | `group` | premier groupe nommé d'une partition nommée, dans l'ordre ScoDoc ❓ (TD ? TP ?) ; aucun → chaîne vide |

## Questions ouvertes

1. ❓ Correspondance `DISP` (voir §1) et sens exact d'`EXC` pour le département.
2. ❓ `"~"` sur une évaluation passée : ne rien afficher (choix actuel) ou afficher « en attente » ?
3. ❓ Quelle partition sert de « groupe » affiché (TD, TP, parcours) ?
4. ❓ Semestres à parcours : un bulletin ne contient que les modules suivis par l'étudiant. Les évaluations d'un parcours
   absent du bulletin d'exemple manquent au programme ; la sync (issue 11) doit ignorer proprement une note dont
   l'évaluation est inconnue, ou le programme doit être construit à partir de plusieurs bulletins.
