# Revue de sécurité avant la production (VEN-295)

Périmètre : backend Spring Boot (`backend/`), configuration de déploiement de la branche VEN-297 (`compose.prod.yaml`,
`deploy/Caddyfile`), historique git. Date de la revue : 9 décembre 2026. Les constats sont classés par gravité ; les
risques résiduels (ce que cette issue ne règle pas) sont listés à la fin.

## 1. Ce qui a été ajouté

| Mesure | Où | Vérifié par |
| -- | -- | -- |
| Limitation de débit (Bucket4j + Caffeine) | `RateLimitFilter`, `RateLimitRule`, `SecurityConfig` (chaîne API) | `RateLimitFilterTest`, `RateLimitRuleTest`, `RateLimitSecurityChainTest`, `HardeningIT` |
| Corps de requête limité à 64 Ko (413) | `RequestSizeLimitFilter` | `RequestSizeLimitFilterTest`, `HardeningIT` (vrai Tomcat) |
| Aucun en-tête `Server`, pas de page « whitelabel », multipart désactivé | `application.yml` | `HardeningIT` |
| Limites Tomcat (`max-swallow-size`, `max-http-form-post-size`) | `application.yml` | voir la section 3 |
| IP client derrière Caddy | `application-prod.yml` (`forward-headers-strategy: native`) | `HardeningIT` |
| Dependabot | `.github/dependabot.yml` | -- |

### Règles de limitation de débit

| Règle | Chemin (préfixe) | Limite | Clé |
| -- | -- | -- | -- |
| `CAS_LOGIN` | `/api/auth/cas/login` | 20 par minute | IP, toujours |
| `SEARCH` | `/api/me/search` | 60 par minute | `userId`, sinon IP |
| `EXPORT` | `/api/me/export` | 3 par heure | `userId`, sinon IP |
| `DEFAULT` | `/api/` | 300 par minute | `userId`, sinon IP |

La règle la plus précise gagne (`RateLimitRule.forPath`) : un export n'est compté que par `EXPORT`. Le remplissage est
progressif (un jeton revient tous les 20 min pour l'export, toutes les 3 s pour la règle `CAS_LOGIN`) ; un seau vide donne
un 429 `RATE_LIMITED` (ProblemDetail) avec `Retry-After` en secondes. Les valeurs se surchargent par
`evalio.rate-limit.limits.<règle>.capacity` / `.period` ; le profil `test` les relève pour que les tests d'intégration ne
se bloquent pas entre eux. Compteur Micrometer `evalio.ratelimit.rejected{rule=...}` (Prometheus :
`evalio_ratelimit_rejected_total`).

**Pourquoi après l'authentification ?** Le filtre est placé après l'`AuthorizationFilter` pour que le `SecurityContext`
soit rempli : on connaît alors l'utilisateur et on le compte lui, pas son adresse. Avant l'authentification tout le monde
est anonyme, donc seule l'IP est disponible, et toute une salle de TD derrière la même passerelle NAT partagerait un seau.
La contrepartie est que les requêtes déjà refusées par l'autorisation (401, 403) ne sont pas comptées (voir R3).

## 2. Constats

### Corrigés dans cette issue

- **F1, moyen. Aucune limite de débit** : l'export RGPD (lourd, toutes les données du compte), la recherche et le départ de
  login CAS pouvaient être appelés sans limite. Corrigé par `RateLimitFilter`.
- **F2, moyen. Corps de requête non plafonné** : Tomcat ne limite pas un corps JSON. Contrairement à ce que suggère
  l'énoncé, `server.tomcat.max-swallow-size` et `max-http-form-post-size` ne le font pas non plus (voir la section 3).
  Corrigé par `RequestSizeLimitFilter`.
- **F3, faible. Version du serveur annoncée** : Tomcat envoie `Server: Apache-Tomcat`. Corrigé par
  `server.server-header: ""` ; Caddy fait `header -Server` de son côté pour le SPA.
- **F4, faible. Page d'erreur « whitelabel »** et analyse multipart inutiles : désactivées.

### Constatés, sans action nécessaire

- **Actuator** : `management.endpoints.web.exposure.include = health, info, metrics, prometheus`, sur un **port séparé
  (8081)**, avec sa propre chaîne de sécurité (HTTP Basic, sans état) : seul `GET /actuator/health/**` est public, sans
  détails (`show-details: never`). `compose.prod.yaml` ne publie pas le port 8081, et Caddy ne relaie que le chemin exact
  `/actuator/health` (le reste d'`/actuator/*` répond 404). `env`, `beans`, `heapdump`, `loggers`, etc. ne sont pas
  exposés. Couvert par `ActuatorEndpointsTest`.
- **API joignable uniquement via Caddy** : dans `compose.prod.yaml`, `db` et `api` n'ont pas de `ports:` ; seul `proxy` publie
  80/443. La base est sur un réseau `internal`. C'est la condition pour que l'IP lue dans `X-Forwarded-For` soit fiable.
- **Cookies et en-têtes** : cookie de session `HttpOnly`, `SameSite=Lax`, `Secure` en prod ; HSTS, CSP
  `default-src 'none'`, `X-Frame-Options: DENY`, `Referrer-Policy`, `Permissions-Policy` ; CORS désactivé hors dev ; CSRF
  « SPA » (cookie `XSRF-TOKEN` recopié dans `X-XSRF-TOKEN`).
- **Secrets dans le dépôt** : voir la section 4. Aucun secret réel trouvé.
- **Migrations Flyway** : V1 à V5 non touchées par cette issue ; aucune migration ajoutée.

### À surveiller

- **F5, résolu. Redirection CAS** : `forward-headers-strategy: native` (RemoteIpValve de Tomcat) garde la redirection du
  login en `302` ; avec `framework`, `ForwardedHeaderFilter` répondait `303 See Other`. `HardeningIT` vérifie le 302.
- **F6, faible. Compose de dev** (`backend/compose.yaml`) : PostgreSQL publié sur `0.0.0.0:5432` avec l'identifiant par
  défaut `evalio` / `evalio`. Acceptable sur un poste de dev, à ne jamais copier en prod (le compose de prod ne le fait
  pas). Pour s'en protéger sur un réseau partagé : `"127.0.0.1:${POSTGRES_PORT:-5432}:5432"`.
- **F7, faible. `.gitignore`** : sur cette branche, le `.gitignore` racine n'ignore pas `.env.prod` (seul
  `backend/.gitignore` ignore `.env`). VEN-297 ajoute les règles `.env` / `.env.*` : vérifier qu'elles sont bien fusionnées
  avant de créer un `.env.prod` réel.
- **F8, info. Dépendances** : versions vérifiées sur Maven Central le jour de la revue (Spring Boot 4.2.0, ConfigCat 10.1.0,
  wiremock-spring-boot 4.4.3, Bucket4j 8.23.0 : toutes les dernières). Dependabot (hebdomadaire) prend le relais. Le
  scanner de CVE (`./gradlew dependencyCheck`, OWASP) n'est pas branché : à envisager.

## 3. Limite de 64 Ko : ce qui renvoie réellement 413

Dans Tomcat, `max-http-form-post-size` ne plafonne que les formulaires `application/x-www-form-urlencoded`, et
`max-swallow-size` la quantité de corps que Tomcat lit pour vider la connexion après une réponse d'erreur : aucun des deux ne
limite un corps `application/json`. Constaté avec un vrai Tomcat : avec ces deux réglages à 64 Ko et la limite du filtre relevée, un JSON de 128 Ko à 2 Mo, avec
ou sans `Content-Length`, n'est pas refusé en 413 et atteint la couche applicative.

`RequestSizeLimitFilter` (filtre du conteneur, avant Spring Security, `evalio.request-limits.max-body-size`, 64 Ko par
défaut) :

1. `Content-Length` > 64 Ko : 413 `PAYLOAD_TOO_LARGE` immédiat, sans lire le corps, `Connection: close` ;
2. corps « chunked » (pas de `Content-Length`) : le flux est compté à la lecture, la lecture échoue au-delà de la limite
   et la réponse, quelle qu'elle soit (le convertisseur JSON écrirait un 400), est remplacée par le 413.

Un corps que personne ne lit n'est pas compté (par exemple une requête anonyme refusée en 401 avant le contrôleur) : il n'est
alors jamais traité, et Tomcat le « avale » au plus sur 64 Ko (`max-swallow-size`) avant de fermer la connexion.

`PAYLOAD_TOO_LARGE` est un nouveau code d'erreur (`ErrorCode`, statut 413). Le front et le mobile acceptent les codes
inconnus (`ApiErrorCode` accepte tout `string`), mais le type union de `packages/shared` ne le liste pas encore.

## 4. Recherche de secrets dans l'historique git

Analyse faite sur **toutes les branches** (`git log --all -p`) par motifs : `password|secret|token|api[_-]?key` suivis d'une
valeur, clés privées PEM, jetons `ghp_` / `sk-` / `AKIA` / `xox*`, et fichiers `.env*`, `.pem`, `.key`, `.p12`, `.jks`
jamais ajoutés. `gitleaks` n'est pas installé sur le poste ni disponible en image locale : non exécuté (voir R7).

Résultat : **aucun secret réel**. Les seules correspondances sont :

- des valeurs de test : `test-only-key`, `dev-only-key`, `secret-de-test`, `actuator-secret`, `secret-upstream-token`,
  `dev-salt` (sel de dev public, documenté comme tel : le démarrage prod échoue si `EVALIO_FEATURE_FLAGS_USER_SALT` est
  absent) ;
- des modèles `*.env.example` : `backend/.env.example` (`evalio` / `evalio`, base de dev locale) et `.env.prod.example`
  (valeurs vides, à renseigner sur le serveur) ;
- des noms de classes ou de constantes (`CsrfToken`, `XSRF-TOKEN`, `UsernamePasswordAuthenticationToken`).

Les valeurs sans défaut en prod (`DB_*`, `EVALIO_CAS_KEY`, `EVALIO_FEATURE_FLAGS_USER_SALT`) font échouer le démarrage si elles
manquent, au lieu de retomber sur un secret de dev.

## 5. Exigences sur le reverse proxy (Caddy)

Le filtre lit `request.getRemoteAddr()`. Derrière un proxy, c'est l'IP du proxy, sauf si l'API relit `X-Forwarded-For` :
`server.forward-headers-strategy: native` (profil `prod`) le fait avec le `RemoteIpValve` de Tomcat (en-têtes
`X-Forwarded-For` / `X-Forwarded-Proto`, pas le `Forwarded` standard). Le valve ne croit ces en-têtes que si la connexion
vient d'un proxy interne (`server.tomcat.remoteip.internal-proxies`, par défaut les plages privées 10/8, 172.16/12,
192.168/16, 127/8, ::1…), ce qui couvre Caddy sur le réseau Docker. Ces en-têtes ne sont fiables que si :

1. **L'API n'est joignable que par Caddy.** Vérifié dans `compose.prod.yaml` : `api` n'a pas de `ports:`, seul `proxy`
   publie 80/443. Quiconque atteindrait l'API directement pourrait choisir son IP (donc contourner la limite). Ne jamais
   publier le port 8080 (ni 8081).
2. **Caddy écrase `X-Forwarded-For`.** `reverse_proxy` pose `X-Forwarded-For` avec l'IP du client et, dans les versions
   récentes de Caddy 2 (comportement par défaut de `reverse_proxy`), remplace les `X-Forwarded-*` reçus d'un client non déclaré comme proxy de confiance. L'image du
   proxy est `caddy:2-alpine`. La configuration actuelle de `deploy/Caddyfile` convient : **elle ne déclare aucun `trusted_proxies`**, ce qu'il faut
   conserver.
3. **Si Evalio passe un jour derrière un autre proxy ou un CDN** (par exemple Cloudflare), il faut déclarer ses plages dans
   les options globales de Caddy (`servers { trusted_proxies static <plages> ; client_ip_headers X-Forwarded-For }`),
   sinon tout le trafic partagerait l'IP du CDN.

Ajout recommandé au Caddyfile (non appliqué ici : la branche VEN-297 n'est pas modifiée par cette issue) : plafonner le corps
dès Caddy, avant même l'API, dans le bloc de l'API :

```caddyfile
handle /api/* {
	request_body {
		max_size 64KB
	}
	reverse_proxy api:8080
}
```

Caddy répond alors 413 (texte brut) sans solliciter l'API ; `RequestSizeLimitFilter` reste la défense en profondeur et fournit
le ProblemDetail attendu par le front quand la limite est franchie en passant directement par l'API (tests, accès interne).

## 6. Risques résiduels

- **R1. Seaux en mémoire, par instance.** Les compteurs vivent dans la JVM (Caffeine, expiration 2 h sans usage, 100 000
  seaux au plus) : un redémarrage les remet à zéro, et deux instances de l'API auraient chacune leurs seaux (limite
  effective multipliée par le nombre d'instances). Acceptable pour une seule instance (cas actuel). Au-delà : Bucket4j sur
  Redis ou PostgreSQL, ou limitation au niveau de Caddy.
- **R2. L'IP comme clé, derrière un NAT.** Pour les routes anonymes (le login CAS), tous les étudiants d'un même campus
  partagent probablement une IP publique : 20 départs de connexion par minute pour tout le campus peuvent suffire un jour de
  rentrée. À surveiller avec le compteur `evalio.ratelimit.rejected{rule="CAS_LOGIN"}` et à relever
  (`evalio.rate-limit.limits.cas-login.capacity`) au besoin. Dans l'autre sens, un attaquant disposant d'un bloc IPv6 (/64)
  change d'adresse à volonté : la limite par IP ne l'arrête pas (clé par préfixe /64 à envisager).
- **R3. Requêtes refusées par l'autorisation non comptées.** Placé après l'`AuthorizationFilter`, le filtre ne voit pas les
  requêtes anonymes sur des routes protégées (401) ni les 403. Ces réponses sont bon marché (pas d'accès base), mais un
  flot de 401 n'est pas limité par l'application : à traiter au niveau de Caddy ou d'un pare-feu si nécessaire.
- **R4. `/login/cas` non limité.** Le retour du CAS (`GET /login/cas?ticket=...`) est hors de `/api/` et n'est donc couvert par
  aucune règle ; chaque appel avec un faux ticket déclenche une validation auprès du serveur CAS de l'ENT. À limiter par IP
  (règle supplémentaire ou Caddy) si on observe des abus.
- **R5. Éviction par saturation.** Un attaquant qui change d'IP des dizaines de milliers de fois peut faire sortir des seaux
  légitimes du cache (borne de 100 000) et ainsi remettre à zéro leurs compteurs. Peu probable en pratique, et une IPv6
  nécessite de toute façon R2.
- **R6. `X-Forwarded-For` et réseau interne.** Avec `native`, le `RemoteIpValve` ne croit l'en-tête que d'un émetteur en
  adresse privée. Tout conteneur du même réseau Docker que l'API pourrait donc encore choisir son IP : la sécurité repose
  sur l'isolation réseau (point 1 de la section 5) et sur le fait que seul Caddy partage ce réseau avec l'API.
- **R7. Pas de scan de secrets automatique.** `gitleaks` n'a pas été exécuté (absent du poste). À ajouter en CI
  (`gitleaks/gitleaks-action`) pour que le contrôle ne dépende pas d'une revue manuelle.
- **R8. Journaux.** Un refus de limitation écrit `règle` et une empreinte salée de la clé (propre à l'instance, change à
  chaque démarrage) : ni IP ni identifiant. Sous attaque, une ligne par requête refusée peut remplir les journaux : le compteur
  `evalio.ratelimit.rejected` est l'indicateur à surveiller, et l'alerte est à brancher dans le monitoring (issue 34).
