# Calcul des moyennes

Règles appliquées par `fr.evalio.backend.features.grades.calc` (`GradeCalculator`, `FormulaFormatter`) et résumées
sur la page `/confidentialite`. Chaque exemple ci-dessous est repris tel quel par `GradeCalculatorTest` et
`FormulaFormatterTest`.

## Principe

1. **La moyenne officielle ScoDoc l'emporte toujours.** Quand ScoDoc publie une moyenne (table
   `official_average`), c'est elle qu'Evalio affiche. Le calcul local n'est qu'un repli, et une moyenne d'UE BUT
   n'est jamais recalculée à la main (elle dépend des poids par UE).
2. Les moyennes sont calculées à la volée, jamais stockées.
3. Tout est calculé en `BigDecimal` pleine précision ; seul le résultat est arrondi au centième, **arrondi
   commercial** (HALF_UP : 10,005 → 10,01).

## Statuts d'une note

| Statut | Signification | Dans la moyenne |
| --- | --- | --- |
| `NOTE` | note publiée | ramenée sur 20, pondérée par son coefficient |
| `ABS` | absence non justifiée | **compte 0/20** |
| `ABJ` | absence justifiée | exclue |
| `DISP` | dispense | exclue |
| `ATT` | en attente de publication | exclue |

Pourquoi une `ABS` compte 0 alors qu'une `ABJ` est exclue : une absence non justifiée est une évaluation manquée
et sanctionnée, alors qu'une absence justifiée (ou une dispense) neutralise l'évaluation sans pénaliser
l'étudiant ; une évaluation en attente n'a simplement pas encore de note.

## Moyenne de module (repli local)

```
moyenne = Σ (note sur 20 × coef) ÷ Σ coef     sur les évaluations NOTE et ABS
note sur 20 = note × 20 ÷ barème
```

Aucune évaluation comptée (ou Σ coef = 0) → pas de moyenne (`null`).

Exemple R1.03 (mocks du front) :

| Évaluation | Statut | Note | Coef |
| --- | --- | --- | --- |
| Représentation des données | NOTE | 18/20 | 1 |
| Architecture et processeur | NOTE | 11/20 | 1 |
| Logique combinatoire | NOTE | 9/20 | 2 |
| Assembleur : prise en main | ABS | 0 | 1 |
| Organisation de la mémoire | ABJ | – | 1 |
| Synthèse du semestre | ATT | – | 3 |

```
(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20
```

4 évaluations comptées sur 6, dont 1 absence comptée 0.

Autres exemples testés :

| Cas | Calcul | Résultat |
| --- | --- | --- |
| 16/20 (coef 1) + ABS (coef 1) | (16 × 1 + 0 × 1) ÷ 2 | 8,00 |
| 12/20 + ABJ, ATT et DISP (coef 5 chacune) | 12 × 1 ÷ 1 | 12,00 |
| ABJ seulement | rien n'est compté | pas de moyenne |
| 15/20 et ABS, coefficients 0 | Σ coef = 0 | pas de moyenne |
| 7/10 (coef 1) + 10/20 (coef 3) | (14 × 1 + 10 × 3) ÷ 4 | 11,00 |
| 10,01/20 + 10/20 | 20,01 ÷ 2 = 10,005 | 10,01 (HALF_UP) |
| 25,01/50, 25,01/50, 50,035/100 | (10,004 + 10,004 + 10,007) ÷ 3 = 10,005 | 10,01 (arrondir chaque note d'abord donnerait 10,00) |

Propriété vérifiée sur 1 000 tirages aléatoires : avec uniquement des `NOTE`, la moyenne est toujours comprise
entre la plus petite et la plus grande note (sur 20).

## Formule affichée

- Plusieurs notes : `(18 × 1 + 11 × 1 + 9 × 2 + 0 × 1) ÷ 5 = 9,40/20`.
- Une seule note : pas de parenthèses, `14,50 × 1 ÷ 1 = 14,50/20`.
- Notes (sur 20), coefficients et Σ coef entiers sans décimale (`18`), sinon 2 décimales (`14,50`, `0,50`) ; la
  moyenne finale a toujours 2 décimales. Virgule décimale française, sans séparateur de milliers, quelle que soit
  la locale de la JVM.
- Si la moyenne officielle ScoDoc diffère du calcul local (ou s'il n'y a pas de calcul local) : « Moyenne
  officielle ScoDoc ».
- Rien de compté et pas d'officielle : « Aucune note comptée ».

## Statut d'une UE

Même règle que `ueStatus()` dans `frontend/src/lib/grade.ts`, seuil 10 :

| Moyenne | UE complète (plus aucune `ATT`) | Statut |
| --- | --- | --- |
| aucune | – | en cours |
| < 10 | – | non validée |
| ≥ 10 | oui | validée |
| ≥ 10 | non | en cours |

### Moyenne d'une UE et moyenne d'un module dans l'UE

La moyenne d'une UE (`GET /api/me/ues`) est **toujours la moyenne officielle ScoDoc** (`official_average`,
`scope = UE`) ; sans elle, `average = null` (statut « en cours »). Elle n'est jamais recalculée à la main : elle
dépend des moyennes de ressources et SAÉ **dans cette UE**, que ScoDoc publie séparément
(`scope = MODULE_IN_UE`, exposée en `averageInUe` dans `UeDetail.modules`) et qui peuvent différer de la moyenne du
module toutes UE confondues (`scope = MODULE`, `average`) pour une ressource présente dans plusieurs UE. `averageInUe`
vaut `null` quand ScoDoc ne la publie pas (jamais déduite). Avec `averageInUe` et le coefficient du module dans l'UE,
le simulateur « Quelle note me faut-il ? » retrouve exactement la moyenne de l'UE :
`Σ (averageInUe × coefficient) ÷ Σ coefficient`.

`weightedFormula` d'une UE : `188,40 points ÷ 20 coefficients = 9,42/20` (points = Σ moyenne dans l'UE × coefficient,
avec la moyenne du module à défaut de `averageInUe`) quand cette somme retrouve la moyenne officielle arrondie ;
sinon « Moyenne officielle ScoDoc » ; sans moyenne officielle « Aucune moyenne d'UE publiée ».

**Évaluations à venir** d'une UE : évaluations de ses modules (coefficient dans l'UE > 0) sans note ou `ATT`, datées
d'aujourd'hui (incluse) ou plus tard. `ABS`, `ABJ`, `DISP` et les notes n'y figurent jamais. Une évaluation sans date
est exclue (on ne peut pas dire qu'elle est à venir). Un module de coefficient 0 dans l'UE est listé mais ne pèse pas :
ni complétude, ni évaluation à venir.

## Alerte « attention »

Parmi les UE dont la moyenne est < 10, celle à laquelle il manque le moins de points
(`pointsMissing = 10 − moyenne`). Exemple des mocks : UE1.3 à 9,42 → il manque 0,58 point.

## Évolution

Rejeu chronologique : à chaque date où une note a été publiée, on recalcule chaque moyenne de module avec les notes
publiées jusqu'à cette date, puis la moyenne générale pondérée par le poids des modules (modules sans note
ignorés). Exemple avec R1.03 seul :

| Date | Notes publiées | Moyenne |
| --- | --- | --- |
| 22/10 | ABS | 0,00 |
| 05/11 | + 9 (coef 2) | (0 + 18) ÷ 3 = 6,00 |
| 12/11 | + 11 | (0 + 18 + 11) ÷ 4 = 7,25 |
| 20/11 | + 18 | 47 ÷ 5 = 9,40 |

Dans `GET /api/me/dashboard`, le poids d'un module est la somme de ses coefficients dans les UE (ceux qui sont > 0)
et la date de publication d'une note est le jour (Paris) où Evalio l'a vue pour la première fois
(`grade.first_seen_at`) : après une première synchronisation, toutes les notes ont le même jour et la courbe n'a qu'un
point. C'est un rejeu local sur les notes : il peut différer de la moyenne générale officielle (`overallAverage`),
qui vient toujours de ScoDoc (`scope = SEMESTER`) et n'est jamais recalculée.

## Poids d'une évaluation dans son module

`coef ÷ Σ coefs de toutes les évaluations du module` (y compris en attente), arrondi à 4 décimales. Exemple :
la soutenance finale de SAÉ1.03 (coef 1 sur 2) pèse 0,5.
