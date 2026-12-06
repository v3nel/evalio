# Evalio design reference (Figma "AppDesign")

Captured from the Figma desktop app (Figma MCP could not access the file). Images in `mobile/` and `web/`.
The file defines **no Figma variables / styles**: hex values below are read from "Selection colors" of each frame.

## Palette

| Token | Hex | Usage |
| --- | --- | --- |
| `primary` | `#234B8A` | Logo "Evalio", primary buttons (mobile), links, active nav item text, chart line |
| `primary-soft` | `#EDF2FA` | Active nav item bg, "Nouveau" badge bg, selected semester row, simulation result card |
| `text` | `#20242C` | Headings, body |
| `text-muted` | `#616975` | Secondary text, captions |
| `text-subtle` | `#B6BCC5` | Placeholder, disabled, chart grid labels |
| `border` | `#E4E7EC` | Card borders, separators |
| `surface` | `#F6F7F9` | Sidebar bg, summary card bg, table header bg, chips |
| `bg` | `#FFFFFF` | Page / cards |
| `success` | `#24704D` | Score ≥ 12 (approx.), "Validée" progress bar |
| `success-soft` | `#EDF6F0` | Score pill bg (green) |
| `warning` | `#925D12` | Score 10–12 / "En cours" |
| `warning-soft` | `#FBF3E5` | Score pill bg (amber) |
| `danger` | `#AF3939` | Score < 10, "Non validée" |
| `danger-soft` | `#FBEFEF` | Score pill / "Non validée" badge bg |
| `brand-um` | `#CE2C43` | **Web login CTA only** ("Se connecter avec l'ENT") |

Score colour rule observed: 18,00/15,00/14,50/13,50/12,00/14,10 green; 11,20/11,00/10,00 amber; 9,42/9,40/9,00/8,50/0,00 red.
→ green ≥ 12, amber 10 ≤ x < 12, red < 10 (inferred, not written in Figma).

## Typography

Sans-serif grotesque, visually **Inter** (not confirmed from a text-style panel; no text styles defined).
Big numbers: semibold ~44–48px with a small muted "/20" suffix. Headings semibold. French number format (comma decimal: `12,37`).

## Mobile (390 × 844, iOS-like)

1. **Connexion** – `mobile/01-connexion.jpg`: "Evalio" + "IUT Montpellier-Sète", hero "Votre parcours, en clair.", navy full-width CTA "Se connecter avec l'ENT →", CAS helper text, privacy note, footer "BUT Informatique · Université de Montpellier" + link "Protection des données".
2. **Accueil** – `mobile/02-accueil.jpg`: header (logo, semester chip "S1 · 2026-2027 ⌄", bell with dot), "Bonjour {prénom}", summary card (Moyenne du semestre 12,37/20, "5 sur 6 UE ≥ 10/20", "Moyenne indicative · Avant jury"), horizontal scroll "Mes UE" cards (code, avg coloured, progress bar, status chip Validée/En cours/Non validée), "Seuil de validation : 10/20", "Dernières notes" list (module code · title, type · evaluation title, date, "Nouveau" badge, score pill), "Tout voir". Bottom tabs: Accueil, Notes, UE, Profil.
3. **Détail UE** – `mobile/03-detail-ue.jpg`: back + "UE1.3" + semester chip, title, avg card (9,42/20 red, "Seuil : 10/20 · 0,58 point à gagner", badge "Non validée"), list "Ressources et SAÉs" (title, "R1.03 · Coef. 6", score pill, chevron) with right label "Coef. UE", collapsible "Quelle note me faut-il ?".
4. **Détail ressource** – `mobile/04-detail-ressource.jpg`: back + "R1.03", title, card (Moyenne de la ressource 9,40/20 + Promotion 11,80/20 · 108 étudiants), "Évaluations" "4 sur 6 prises en compte", rows (title, "TP · 20 nov. · Coef. 1", score pill + status chip Noté/Absent/Absence justifiée; "—" when no score).
5. **Nouvelle note** (bottom sheet) – `mobile/05-nouvelle-note.jpg`: badge "Nouveau", close ×, "Nouvelle note en R4.01 Architecture logicielle", card (eval title, "TP · 20 nov. · Coef. 2", 15,50/20 big green), chip "Semestre 4" + "Cette note concerne un autre semestre que celui affiché sur votre accueil.", CTA "Fermer".
6. **Choisir un semestre** (bottom sheet) – `mobile/06-choisir-semestre.jpg`: rows "Semestre 1 · 2026-2027 / Semestre affiché ✓" (primary-soft), "Semestre 2 · 2026-2027 / À venir · Pas encore de notes", CTA "Terminé".
7. **Composants** – `mobile/07-composants-*.jpg`: status bar, header, tab bar, list rows, "Quelle note me faut-il ?" expanded: "SAÉ1.03 · Soutenance finale / 15 déc. · 50 % de la SAÉ", result card "Pour atteindre 10/20 dans cette UE : 11,40 /20", "Les autres moyennes restent inchangées."

No mobile Profil/Notes-list/Settings screen in Figma → to infer from the design system (flag in PR).

## Web (1440 × 1100)

Layout: left sidebar (surface bg, 180px: logo, "BUT Informatique", nav Tableau de bord / Mes notes / UE / Semestres / Paramètres, footer student name + "Groupe S4 · BUT Informatique" + "IUT Montpellier-Sète"), top bar (semester dropdown "Semestre 1 · 2026-2027", search "Rechercher une ressource…", bell + count badge).

1. **Connexion** – `web/01-connexion*.jpg`: header logo + "IUT Montpellier-Sète", centred card: overline "VOTRE PARCOURS, EN CLAIR", "Bienvenue sur Evalio", text, **red (#CE2C43)** CTA "Se connecter avec l'ENT →", CAS helper, "Vos données restent personnelles." block; footer "BUT Informatique · Université de Montpellier" / "Protection des données".
2. **Tableau de bord** – `web/02-tableau-de-bord-*.jpg`: "Mis à jour le 20 nov. à 14:32", summary band (Moyenne 12,37/20 "Moyenne indicative des 6 UE" | "5 sur 6 UE à 10/20 ou plus" | "Un cap à franchir en UE1.3 — Il vous manque 0,58 point… / Simuler ma prochaine note →"), 6 UE cards grid, disclaimer "Statuts indicatifs sur les notes publiées, sous réserve de la décision du jury.", "Dernières notes" card (Toutes mes notes →), "Évolution de la moyenne" line chart (Sept→Nov, threshold dashed at 10), footer "Les moyennes évoluent à chaque nouvelle note publiée." / "Année universitaire 2026-2027".
3. **Détail d'une UE** – `web/03-detail-ue-*.jpg`: breadcrumb "Mes UE / UE1.3", title + badge, band (Moyenne actuelle 9,42 | Objectif 10,00/20 "Soit 0,58 point à gagner" | "Chaque coefficient compte."), table Ressource/SAÉ – Coefficient – Moyenne with arrow, "Moyenne pondérée : 188,40 points ÷ 20 coefficients = 9,42/20", card "Quelle note me faut-il ?" (select of upcoming evaluation, result "Note minimale pour atteindre 10/20 : 11,40/20", badge "Simulation", hypothesis text), footer "Validation définitive après délibération du jury. Les simulations ne modifient pas vos notes."
4. **Détail d'une ressource** – `web/04-detail-ressource-*.jpg`: breadcrumb "Mes notes / R1.03", band (Moyenne 9,40 | "4 évaluations prises en compte sur 6 dont une absence notée 0/20" | Moyenne de la promotion 11,80/20 "108 étudiants · À titre indicatif"), table Évaluation/Type/Date/Coef./Note /20/Statut with filter "Tous les statuts", "Nouvelle note publiée" marker, statuses Noté/Absent/Absence justifiée/En attente, formula line, "Comprendre votre moyenne" (ABS = 0, ABJ & ATT excluded), "Cette ressource contribue à" (UE links + coefficient), footer "Les notes sont synchronisées depuis votre ENT. En cas d'erreur, contactez votre enseignant."
5. **Composants** – `web/05-composants.jpg`.

No web screens for: Mes notes (list), UE (list), Semestres, Paramètres, admin, 404/erreur → infer.

## Inconsistencies to flag

- Login CTA is **red #CE2C43 on web** but **navy #234B8A on mobile**.
- Tab bar mobile "Notes"/"UE"/"Profil" vs web nav "Mes notes"/"UE"/"Semestres"/"Paramètres".
