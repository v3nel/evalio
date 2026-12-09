#!/usr/bin/env bash
# Déploie un tag de version d'Evalio sur ce serveur : checkout du tag, pull de l'image de l'API, up -d, attente du
# healthcheck. Installé par bootstrap.sh dans /usr/local/bin/evalio-deploy (propriété de root).
#
# Usage :
#   evalio-deploy v1.2.3          # à la main, en tant que « evalio » : sudo -iu evalio evalio-deploy v1.2.3
#   ssh evalio@serveur v1.2.3     # via la clé de déploiement (commande forcée), le tag arrive dans
#                                 # SSH_ORIGINAL_COMMAND : c'est TOUT ce que cette clé peut faire.
#
# Un tag plus ancien que l'actuel est un rollback. Rien de secret n'est affiché (sortie visible dans les journaux de
# GitHub Actions, publics pour un dépôt public) : ni .env.prod, ni « docker compose config », ni journaux de l'API.
#
# Variables d'environnement (hors SSH : un client ne peut pas les injecter) : EVALIO_APP_DIR, EVALIO_BACKUP_DIR.
set -euo pipefail

app_dir=${EVALIO_APP_DIR:-/opt/evalio}
backup_dir=${EVALIO_BACKUP_DIR:-/var/backups/evalio}
env_file=.env.prod
compose=(docker compose --env-file "$env_file" -f compose.prod.yaml)

log() { printf '[evalio-deploy] %s\n' "$*"; }
die() { printf '[evalio-deploy] ERREUR : %s\n' "$*" >&2; exit 1; }

tag=${1:-${SSH_ORIGINAL_COMMAND:-}}
[[ -n $tag ]] || die "tag manquant (usage : evalio-deploy v1.2.3)"
# Liste blanche stricte : le tag finit dans une commande git et dans .env.prod.
[[ $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+(-[0-9A-Za-z.]+)?$ ]] || die "tag invalide (attendu : vMAJEUR.MINEUR.PATCH[-suffixe])"

cd "$app_dir" || die "$app_dir introuvable (lancer bootstrap.sh)"
[[ -f $env_file ]] || die "$app_dir/$env_file introuvable (le créer depuis deploy/.env.prod.example)"
[[ -d .git ]] || die "$app_dir n'est pas un clone git (lancer bootstrap.sh)"

# Un seul déploiement à la fois.
exec 9>"$app_dir/.deploy.lock"
flock -n 9 || die "un autre déploiement est en cours"

# --- Garde-fous sur .env.prod (sans jamais l'afficher) ---
perms=$(stat -c '%a' "$env_file")
[[ $perms == 600 ]] || die "$env_file doit être en 600 (actuellement $perms) : chmod 600 $env_file"
if grep -qE 'CHANGE_ME|example\.(fr|com|org)' < <(grep -vE '^[[:space:]]*#' "$env_file"); then
	die "$env_file contient encore des valeurs d'exemple (CHANGE_ME, example.fr) : le renseigner"
fi
domain=$(grep -E '^EVALIO_DOMAIN=' "$env_file" | tail -n1 | cut -d= -f2-)
[[ -n $domain && $domain != localhost ]] || die "EVALIO_DOMAIN doit être le domaine public (pas vide, pas localhost)"

# --- Tag ---
log "récupération des tags"
git fetch --tags --force --prune origin
git rev-parse -q --verify "refs/tags/$tag^{commit}" >/dev/null || die "le tag $tag n'existe pas dans le dépôt"

previous=$(grep -E '^EVALIO_TAG=' "$env_file" | tail -n1 | cut -d= -f2- || true)

# --- Sauvegarde exigée avant une migration Flyway ---
# Les migrations ne se rollbackent pas : si le jeu de migrations change entre le tag actuel et le tag visé (dans un
# sens comme dans l'autre), on exige une sauvegarde de moins d'une heure. Premier déploiement (aucun tag connu) : base vide.
if [[ -n $previous ]] && git rev-parse -q --verify "refs/tags/$previous^{commit}" >/dev/null; then
	if ! git diff --quiet "refs/tags/$previous" "refs/tags/$tag" -- backend/src/main/resources/db/migration; then
		log "migrations Flyway différentes entre $previous et $tag"
		recent=$(find "$backup_dir" -maxdepth 1 -type f \( -name '*.dump' -o -name '*.dump.age' \) -mmin -60 -print -quit 2>/dev/null || true)
		if [[ -z $recent ]]; then
			die "aucune sauvegarde de moins d'1 h dans $backup_dir. Faire la sauvegarde (docs/exploitation/deploiement.md, section « Sauvegarde avant migration ») puis relancer."
		fi
		log "sauvegarde récente trouvée"
	fi
fi

log "checkout $tag"
git checkout --quiet --detach "refs/tags/$tag"

# Mémorise le tag déployé dans .env.prod (même fichier, mêmes droits) : un « docker compose up -d » manuel ultérieur
# reste sur ce tag au lieu de retomber sur « latest ».
if grep -qE '^EVALIO_TAG=' "$env_file"; then
	sed -i "s|^EVALIO_TAG=.*|EVALIO_TAG=$tag|" "$env_file"
else
	printf 'EVALIO_TAG=%s\n' "$tag" >>"$env_file"
fi
chmod 600 "$env_file"
export EVALIO_TAG=$tag

"${compose[@]}" config -q # valide la syntaxe et les variables obligatoires, sans rien afficher

# --- Image de l'API : le workflow backend-image.yml la publie au même moment que le tag, d'où les tentatives ---
log "pull de l'image api:$tag"
pulled=0
for attempt in $(seq 1 20); do
	if "${compose[@]}" pull --quiet api; then
		pulled=1
		break
	fi
	log "image pas encore disponible (tentative $attempt/20), nouvelle tentative dans 30 s"
	sleep 30
done
[[ $pulled -eq 1 ]] || die "image ghcr.io/v3nel/evalio-backend:$tag introuvable (build en cours ? paquet privé : docker login ghcr.io)"

# --- Démarrage : les migrations Flyway se jouent au démarrage de l'API ; le front est reconstruit depuis le tag ---
log "docker compose up -d"
"${compose[@]}" up -d --build --remove-orphans

log "attente du healthcheck de l'API (jusqu'à 3 min)"
cid=$("${compose[@]}" ps -q api)
[[ -n $cid ]] || die "conteneur api introuvable"
status=starting
for _ in $(seq 1 36); do
	status=$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}none{{end}}' "$cid")
	[[ $status == healthy ]] && break
	[[ $status == unhealthy ]] && break
	sleep 5
done
if [[ $status != healthy ]]; then
	die "l'API n'est pas saine ($status). Voir sur le serveur : docker compose -f $app_dir/compose.prod.yaml logs --tail 100 api. Pas de rollback automatique : une migration a pu s'appliquer (procédure de rollback dans docs/exploitation/deploiement.md)."
fi

docker image prune -f >/dev/null
log "OK : $tag déployé (précédent : ${previous:-aucun})"
