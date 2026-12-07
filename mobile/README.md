# Evalio mobile (iOS / Android)

App Expo (SDK 58, React Native 0.88, TypeScript, Expo Router) de consultation des notes pour les étudiants du BUT Informatique de l’IUT Montpellier-Sète. Elle suit la maquette Figma **AppDesign**, page « Mobile App » : référence dans [`docs/design.md`](../docs/design.md) et captures dans [`docs/design/mobile/`](../docs/design/mobile/).

Les types de l’API, le client HTTP (session, CSRF, ProblemDetail), les règles de calcul, le formatage, la palette et les données de démonstration viennent de [`@evalio/shared`](../packages/shared). Ils sont importés en source TypeScript : Metro résout le workspace npm (support monorepo d’Expo, sans configuration supplémentaire).

## Démarrage

Installer **depuis la racine** du dépôt (workspaces npm, un seul `package-lock.json`) :

```bash
npm ci                      # à la racine
cd mobile
cp .env.example .env.local  # optionnel
npx expo start              # Expo Go suffit en mode mock
```

| Variable               | Défaut                                 | Effet                                                                                                |
| ---------------------- | -------------------------------------- | ---------------------------------------------------------------------------------------------------- |
| `EXPO_PUBLIC_API_URL`  | vide                                   | Origine de l’API Spring, sans `/` final. Sur un téléphone physique, l’IP du poste (pas `localhost`). |
| `EXPO_PUBLIC_API_MODE` | `mock` si l’URL est vide, `http` sinon | `mock` : données des maquettes en mémoire (Camille Martin, S1 2026-2027). `http` : API réelle + CAS. |

Les variables `EXPO_PUBLIC_*` sont incluses en clair dans le bundle : **aucun secret**.

Le mode `http` demande un **build de développement** (`npx expo run:ios` / `npx expo run:android`, ou `eas build --profile development`) : il utilise le module natif local [`modules/evalio-cookies`](modules/evalio-cookies), absent d’Expo Go.

## Scripts

| Commande                | Rôle                                                    |
| ----------------------- | ------------------------------------------------------- |
| `npm start`             | Serveur Metro (`expo start`)                            |
| `npm run ios` / android | Build natif local et lancement (simulateur / émulateur) |
| `npm run lint`          | ESLint (même base que le web, `no-console` en erreur)   |
| `npm run format:check`  | Prettier                                                |
| `npm run typecheck`     | `tsc --noEmit`                                          |
| `npm test`              | Jest (`jest-expo`) + Testing Library React Native       |
| `npm run export`        | `expo export` iOS + Android (bundles JS de production)  |
| `npm run doctor`        | `expo-doctor`                                           |

CI : [`.github/workflows/mobile.yml`](../.github/workflows/mobile.yml) (lint, Prettier, typecheck, tests, `expo-doctor`, export iOS + Android).

## Écrans

| Route                | Écran                                                        | Source                   |
| -------------------- | ------------------------------------------------------------ | ------------------------ |
| `/connexion`         | Connexion ENT                                                | Figma 01                 |
| `/connexion-ent`     | Page CAS dans une WebView (mode `http`)                      | Déduit                   |
| `/` (onglet Accueil) | Accueil : puce semestre, cloche, résumé, carrousel UE, notes | Figma 02                 |
| feuille              | Nouvelle note (à l’ouverture, ou via la cloche)              | Figma 05                 |
| feuille              | Choisir un semestre                                          | Figma 06                 |
| `/ue/[ueId]`         | Détail UE + « Quelle note me faut-il ? »                     | Figma 03 + composants 07 |
| `/notes/[moduleId]`  | Détail ressource / SAÉ                                       | Figma 04                 |
| `/notes` (onglet)    | Mes notes : ressources et SAÉs du semestre                   | Déduit                   |
| `/ue` (onglet)       | Mes UE                                                       | Déduit                   |
| `/profil` (onglet)   | Compte, thème, notifications, export RGPD, déconnexion       | Déduit                   |
| `/confidentialite`   | Protection des données                                       | Déduit (texte du web)    |
| —                    | Compte non rattaché (`STUDENT_NOT_FOUND`), erreurs, vides    | Déduits                  |

Différence assumée avec le web : le bouton de connexion est **bleu marine `#234B8A`** sur mobile (Figma mobile), rouge UM `#CE2C43` sur le web.

## Authentification (CAS)

1. « Se connecter avec l’ENT » ouvre `/connexion-ent` : une **WebView de l’app** charge `${API}/api/auth/cas/login?redirect=/`.
2. L’étudiant saisit ses identifiants **sur la page du CAS** (l’app ne les voit pas et ne stocke aucun mot de passe).
3. Le backend valide le ticket, pose `EVALIO_SESSION` (HttpOnly) et redirige vers `/` sur l’origine de l’API. La WebView intercepte cette navigation avant de la charger (`classifyCasNavigation`) ; `/connexion?error=cas` = échec.
4. Le cookie de session est rendu visible de `fetch` :
   - **Android** : la WebView et `fetch` (OkHttp) partagent déjà `android.webkit.CookieManager` ;
   - **iOS** : `WKHTTPCookieStore` (WebView) et `HTTPCookieStorage` (`fetch`) sont séparés ; le module local `evalio-cookies` (Expo Modules API, Swift / Kotlin, compatible Nouvelle Architecture) recopie les cookies de l’origine de l’API.
5. Le client partagé lit `XSRF-TOKEN` via ce même module (cache synchrone) pour l’en-tête `X-XSRF-TOKEN`.

Pourquoi pas `expo-web-browser` / `openAuthSessionAsync` : `ASWebAuthenticationSession` (iOS) et les Custom Tabs (Android) ont leur propre magasin de cookies, **jamais partagé avec `fetch`** de l’app. Le cookie posé à la fin du CAS y resterait inaccessible, et le backend refuse de toute façon un `redirect` vers un lien profond (`evalio://auth`, 400 `INVALID_REDIRECT`). Voir « Changements backend proposés ».

Déconnexion : `POST /api/auth/logout`, puis suppression des cookies de `fetch` **et** de la WebView (dont la session CAS de l’ENT stockée dans l’app), cache vidé, retour à la connexion. 401 sur n’importe quelle requête : cache vidé, retour à la connexion avec « Votre session a expiré ».

### Changements backend proposés (non faits ici)

- **Échange de jeton mobile** (recommandé) : accepter `redirect=evalio://auth` pour un client mobile identifié, rediriger vers `evalio://auth?code=<code à usage unique, 60 s>` puis `POST /api/auth/mobile/exchange` qui pose la session dans la réponse. L’app pourrait alors utiliser le navigateur système (`openAuthSessionAsync`, gestionnaires de mots de passe, SSO déjà ouvert) et le module de cookies iOS deviendrait inutile.
- **Session unique** : `maximumSessions = 1` (VEN-279) déconnecte le web quand on se connecte sur mobile, et inversement. À arbitrer (2 sessions, ou 1 par type de client).
- **Durée de session** : 30 min d’inactivité, cookie de session sans `Expires` : l’étudiant se reconnecte à chaque ouverture après inactivité. Un jeton de rafraîchissement mobile serait à étudier.

## Nouvelles notes et notifications

- La feuille « Nouvelle note » s’ouvre au lancement pour les notes `isNew` (publiées depuis la connexion précédente, `previous_login_at`) du semestre affiché et du semestre en cours, pas encore vues **sur cet appareil** (identifiants mémorisés localement). La cloche porte un point bleu tant qu’il en reste et rouvre la feuille.
- Notifications **locales** (`expo-notifications`) seulement si « Me signaler les nouvelles notes » est activé dans le profil (`notifyOnNewGrade`, permission demandée à l’activation), et seulement quand des notes arrivent alors que l’app n’est pas au premier plan.
- **Pas de push distant** : aucun serveur de push ni tâche en arrière-plan. Les notifications à app fermée demandent un suivi (Expo Push / APNs / FCM côté backend lors de la synchro ScoDoc).

## Stockage local

Aucun mot de passe ni jeton dans l’app. Le cookie de session reste dans le magasin natif du système. `expo-secure-store` ne contient que la préférence de thème et la liste des notes déjà signalées. `android:allowBackup` est désactivé. Aucun `console.*` dans le code (règle ESLint).

## Accessibilité

Rôles et libellés VoiceOver / TalkBack sur tous les éléments interactifs, notes lues avec leur seuil (« 9,42 sur 20, sous le seuil de 10 » : la couleur n’est jamais seule), cibles ≥ 44 pt, tailles de police dynamiques respectées (plafond ×2, ×1,4 pour les grands chiffres), feuilles modales (`accessibilityViewIsModal`), squelettes annoncés, « Réduire les animations » respecté. Thème clair (maquettes) ou sombre (déduit, contrastes AA testés dans `@evalio/shared`).

## Tests

- `src/components/components.test.tsx` : couleurs des pastilles de note (seuils 10 / 12, thème sombre), puces de statut, carte UE, feuilles « Choisir un semestre » et « Nouvelle note », simulateur.
- `src/test/flows.test.tsx` : parcours sur l’app réelle (Expo Router) branchée sur un **faux backend HTTP** à travers le **vrai client partagé** : sans session → connexion, ouverture de la WebView CAS, accueil → détail UE → détail ressource, feuille « Nouvelle note », erreur 500 + « Réessayer », `STUDENT_NOT_FOUND`, 401 → session expirée, déconnexion (CSRF), changement de semestre, onglets déduits.
- `src/services/auth.test.ts` : classification des navigations CAS, pont de cookies, lecture de `XSRF-TOKEN`.

## À valider sur appareil

Le flux CAS réel (WebView + recopie des cookies iOS, partage Android), la persistance de session après mise en arrière-plan, la permission et l’affichage des notifications locales, VoiceOver / TalkBack, les grandes tailles de police, le thème sombre et l’export partagé (feuille de partage du système).
