# Frontend Evalio

Application React (Vite + TypeScript) de consultation des notes pour les étudiants du BUT Informatique — IUT Montpellier-Sète.

L’interface suit la maquette Figma **AppDesign** (page Web) : connexion ENT, tableau de bord, détail d’UE, détail de ressource. Référence versionnée : [`docs/design.md`](../docs/design.md) et captures dans [`docs/design/web/`](../docs/design/web/).

## Stack

React 19, Vite 8, TypeScript, React Router, TanStack Query, Tailwind CSS 4, Radix, Recharts, Vitest + Testing Library, ESLint, Prettier. Police Inter auto-hébergée (`@fontsource-variable/inter`, pas d’appel à Google Fonts).

Types de l’API, client HTTP et règles de calcul viennent du paquet partagé [`@evalio/shared`](../packages/shared) (réutilisé par l’app mobile).

## Démarrage

Le dépôt est un monorepo npm (workspaces `frontend` et `packages/*`) : installer **depuis la racine**.

```bash
npm ci               # à la racine du dépôt
npm run dev          # ou : cd frontend && npm run dev
```

L’app s’ouvre sur `http://localhost:5173`. En dev elle tourne par défaut **avec des données mock** (Camille Martin, semestre 1 2026-2027), sans backend.

## Scripts (dans `frontend/`)

| Commande               | Rôle                                                       |
| ---------------------- | ---------------------------------------------------------- |
| `npm run dev`          | Serveur de développement (proxy `/api` → `localhost:8080`) |
| `npm run build`        | `tsc -b` + build de production (mode `http`)               |
| `npm run typecheck`    | `tsc -b` seul                                              |
| `npm run lint`         | ESLint                                                     |
| `npm run format:check` | Prettier en vérification (`format` pour corriger)          |
| `npm test`             | Vitest (composants + parcours principal)                   |
| `npm run preview`      | Prévisualiser le build                                     |

## Mode mock / API réelle

| Variable            | Défaut                         | Effet                                                                                                                                            |
| ------------------- | ------------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------ |
| `VITE_API_MODE`     | `mock` en dev, `http` au build | `mock` : API en mémoire, session `sessionStorage`. `http` : API Spring. Figé au build : le mock n’est pas embarqué dans le bundle de production. |
| `VITE_API_BASE_URL` | vide                           | Origine de l’API ; vide = même origine (Caddy en prod, proxy Vite en dev).                                                                       |

Voir [`.env.example`](.env.example). Pour brancher le backend Spring en local :

```bash
VITE_API_MODE=http npm run dev
```

Comportement en mode `http` :

- **Connexion** : redirection pleine page vers `/api/auth/cas/login?redirect=<chemin>` ; le chemin de retour est validé comme côté serveur (pas de `//`, `\`, `://`).
- **Échec CAS** : le backend renvoie sur `/connexion?error=cas`, qui affiche un message d’erreur.
- **401** sur n’importe quelle requête (inactivité de 30 min, durée maximale de 8 h) : cache vidé, retour sur `/connexion` (« Votre session a expiré »).
- **`STUDENT_NOT_FOUND`** sur `/api/me` : écran « Aucun dossier étudiant trouvé » avec déconnexion.
- **Déconnexion** : `POST /api/auth/logout` (204). Si la réponse porte `X-Cas-Logout-Url` (CAS activé, VEN-282), navigation pleine page vers cette URL pour fermer aussi la session ENT ; sinon retour sur `/connexion`.
- **CSRF** : cookie `XSRF-TOKEN` recopié dans `X-XSRF-TOKEN` sur POST/PUT/PATCH/DELETE ; amorçage par `GET /api/auth/csrf` et nouvel essai unique sur un 403 `CSRF`.
- **Erreurs** : ProblemDetail (`code`, `message`/`detail`, `errors[]`) → `ApiError`.

## Feature flags

Le front ne charge pas le SDK ConfigCat. `useFeatureFlag(key, defaultValue)` lit `GET /api/me/features` (TanStack Query, clé `['me', 'features']`). En mode mock, `MOCK_FEATURES` (données mock partagées, `@evalio/shared/mock`) renvoie les mêmes défauts que le backend (`beta-promotion-comparison` à `false`).

## Routes

| Route                   | Écran                                                  | Source                                          |
| ----------------------- | ------------------------------------------------------ | ----------------------------------------------- |
| `/connexion`            | Connexion ENT                                          | Figma 01                                        |
| `/`                     | Tableau de bord                                        | Figma 02                                        |
| `/ue/:ueId`             | Détail d’une UE + simulateur                           | Figma 03                                        |
| `/ressources/:moduleId` | Détail d’une ressource / SAÉ                           | Figma 04                                        |
| `/notes`                | Mes notes (ressources et SAÉs)                         | Déduit                                          |
| `/ue`                   | Liste des UE                                           | Déduit                                          |
| `/semestres`            | Choix du semestre                                      | Déduit (feuille mobile « Choisir un semestre ») |
| `/parametres`           | Profil, thème, notifications, export RGPD, déconnexion | Déduit                                          |
| `/confidentialite`      | Protection des données                                 | Déduit                                          |
| `*`                     | 404                                                    | Déduit                                          |

Les identifiants étudiants ne figurent **jamais** dans l’URL : l’API est scopée `/api/me/...`.

## Accessibilité et responsive

- Repères `header` / `nav` / `main` / `footer`, lien d’évitement « Aller au contenu », un seul `h1` par page.
- Focus clavier visible partout (`:focus-visible`), recherche en combobox ARIA (flèches, Entrée, Échap).
- Vrais tableaux (`caption`, `th scope`), statuts toujours écrits en toutes lettres (la couleur n’est jamais seule).
- Contrastes AA vérifiés par test (`#616975` sur `#F6F7F9` : 5,2:1).
- Jusqu’à 360 px : la barre latérale devient un tiroir (Radix Dialog), la recherche passe derrière un bouton, les bandeaux s’empilent, le tableau des évaluations défile horizontalement.
