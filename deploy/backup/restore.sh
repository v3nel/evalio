#!/usr/bin/env bash
# Restaure une sauvegarde chiffrée d'Evalio dans un conteneur PostgreSQL JETABLE (jamais dans la base de prod), compte
# les lignes de chaque table, et démarre éventuellement l'API dessus pour vérifier /actuator/health.
#
#   restore.sh -i ~/age-evalio.key /var/backups/evalio/evalio-2026-12-09-0217.dump.age
#   restore.sh -i ~/age-evalio.key --with-backend ./sauvegardes/          # dossier : la plus récente
#
# À lancer sur le poste de l'opérateur ou sur une machine de test, PAS sur le serveur de prod : la clé privée age ne
# doit jamais y être (docs/exploitation/sauvegarde.md). Besoin de : docker, age. Récupérer d'abord la sauvegarde :
#   rclone copy <remote>:<dossier>/evalio-AAAA-MM-JJ-HHMM.dump.age .
#
# Options :
#   -i, --identity FICHIER   clé privée age (ou variable EVALIO_RESTORE_IDENTITY). Une clé protégée par phrase de passe
#                            est acceptée (age la demande sur le terminal).
#       --with-backend       démarre ensuite l'API (image ghcr.io/v3nel/evalio-backend) sur la base restaurée, sur un
#                            réseau Docker SANS accès sortant, avec sync ScoDoc, purge RGPD et CAS désactivés, et attend
#                            sa santé (base restaurée UP, readiness UP). Variables : EVALIO_RESTORE_API_IMAGE.
#       --keep               ne supprime ni conteneurs ni réseau à la fin (pour y regarder à la main) ; la commande
#                            de nettoyage est affichée.
#       --db-image IMAGE     image PostgreSQL (postgres:17 par défaut : la même version majeure que la prod).
#
# Aucune donnée personnelle n'est affichée : seulement des comptes de lignes par table. Rien ici ne touche la prod.
set -euo pipefail
umask 077

db_image=${EVALIO_RESTORE_DB_IMAGE:-postgres:17}
api_image=${EVALIO_RESTORE_API_IMAGE:-ghcr.io/v3nel/evalio-backend:latest}
identity=${EVALIO_RESTORE_IDENTITY:-}
with_backend=0
keep=0
source_arg=

usage() { sed -n '2,22p' "${BASH_SOURCE[0]}" | sed 's/^# \{0,1\}//'; }
log() { printf '[evalio-restore] %s\n' "$*"; }
die() { printf '[evalio-restore] ERREUR : %s\n' "$*" >&2; exit 1; }

while [[ $# -gt 0 ]]; do
	case $1 in
		-i | --identity) [[ $# -ge 2 ]] || die "$1 attend un fichier"; identity=$2; shift 2 ;;
		--with-backend) with_backend=1; shift ;;
		--keep) keep=1; shift ;;
		--db-image) [[ $# -ge 2 ]] || die "$1 attend une image"; db_image=$2; shift 2 ;;
		-h | --help) usage; exit 0 ;;
		-*) die "option inconnue : $1" ;;
		*) [[ -z $source_arg ]] || die "un seul fichier ou dossier attendu"; source_arg=$1; shift ;;
	esac
done

[[ -n $source_arg ]] || { usage >&2; exit 1; }
[[ -n $identity ]] || die "clé privée age manquante (-i FICHIER ou EVALIO_RESTORE_IDENTITY)"
[[ -f $identity ]] || die "clé privée introuvable : $identity"
for cmd in docker age; do
	command -v "$cmd" >/dev/null || die "commande introuvable : $cmd"
done

if [[ -d $source_arg ]]; then
	# La plus récente : les noms contiennent la date (AAAA-MM-JJ-HHMM), l'ordre alphabétique est chronologique.
	backup=$(find "$source_arg" -maxdepth 1 -type f -name 'evalio-*.dump.age' | sort | tail -n 1)
	[[ -n $backup ]] || die "aucun evalio-*.dump.age dans $source_arg"
else
	backup=$source_arg
fi
[[ -f $backup ]] || die "sauvegarde introuvable : $backup"
log "sauvegarde : $(basename "$backup") ($(wc -c <"$backup" | tr -d ' ') octets)"

rand() { od -An -tx1 -N"${1:-16}" /dev/urandom | tr -d ' \n'; }
id=$(rand 4)
db=evalio-restore-$id
api=evalio-restore-api-$id
net=evalio-restore-net-$id
db_name=evalio
db_password=$(rand 16)

cleanup() {
	local code=$?
	if [[ $keep -eq 1 ]]; then
		log "conteneurs conservés. Explorer : docker exec -it $db psql -U postgres $db_name"
		log "Nettoyer : docker rm -f $api $db; docker network rm $net"
	else
		docker rm -f -v "$api" "$db" >/dev/null 2>&1 || true
		docker network rm "$net" >/dev/null 2>&1 || true
	fi
	exit "$code"
}
trap cleanup EXIT

t0=$(date +%s)
phase_start=$t0
phase() {
	local now
	now=$(date +%s)
	log "$1 : $((now - phase_start)) s"
	phase_start=$now
}

# Réseau sans accès sortant : ni la base jetable ni l'API de test ne peuvent joindre ScoDoc, le CAS ou ConfigCat.
docker network create --internal "$net" >/dev/null
log "démarrage de $db_image (conteneur jetable $db)"
docker run -d --name "$db" --network "$net" -e POSTGRES_PASSWORD="$db_password" "$db_image" >/dev/null

# pg_isready en TCP : le serveur temporaire de l'initialisation n'écoute que sur socket, on attend le vrai.
ready=0
for _ in $(seq 1 90); do
	if docker exec "$db" pg_isready -q -h 127.0.0.1 -U postgres >/dev/null 2>&1; then
		ready=1
		break
	fi
	sleep 1
done
[[ $ready -eq 1 ]] || die "PostgreSQL n'a pas démarré en 90 s (docker logs $db)"
phase "base jetable prête"

docker exec "$db" createdb -U postgres "$db_name"
# --no-owner / --no-privileges : les rôles de la prod n'existent pas ici, tout appartient à « postgres ».
# --exit-on-error : une erreur de restauration doit échouer, pas être noyée dans les avertissements.
# « pipefail » : une mauvaise clé (age) ou un dump corrompu (pg_restore) fait échouer l'ensemble.
log "déchiffrement et restauration"
age -d -i "$identity" "$backup" |
	docker exec -i "$db" pg_restore -U postgres -d "$db_name" --no-owner --no-privileges --exit-on-error
phase "déchiffrement + restauration"

log "lignes par table (comptes uniquement, aucune donnée affichée)"
docker exec "$db" psql -U postgres -d "$db_name" -At -F ' ' -c "
select table_name, (xpath('/row/c/text()', query_to_xml(format('select count(*) as c from %I.%I', table_schema, table_name), false, true, '')))[1]::text
from information_schema.tables where table_schema = 'public' and table_type = 'BASE TABLE' order by 1" |
	while read -r table count; do printf '  %-28s %s\n' "$table" "$count"; done
migrations=$(docker exec "$db" psql -U postgres -d "$db_name" -At -c "select coalesce(max(version::int), 0) from flyway_schema_history where success and version is not null" 2>/dev/null || echo "?")
log "dernière migration Flyway appliquée : V$migrations"

if [[ $with_backend -eq 1 ]]; then
	log "démarrage de l'API ($api_image) sur la base restaurée"
	docker run -d --name "$api" --network "$net" \
		-e DB_URL="jdbc:postgresql://$db:5432/$db_name" -e DB_USER=postgres -e DB_PASSWORD="$db_password" \
		-e EVALIO_CAS_ENABLED=false -e EVALIO_SYNC_ENABLED=false -e EVALIO_RETENTION_ENABLED=false \
		-e EVALIO_CAS_KEY="$(rand 32)" -e EVALIO_FEATURE_FLAGS_USER_SALT="$(rand 32)" \
		-e SPRING_SECURITY_USER_PASSWORD="$(rand 16)" -e MANAGEMENT_ENDPOINT_HEALTH_GROUP_RESTORE_INCLUDE=db \
		-e EVALIO_CAS_SERVER_URL=https://cas.invalid/cas -e EVALIO_CAS_SERVICE_URL=https://evalio.invalid/login/cas \
		-e EVALIO_SCODOC_BASE_URL=https://scodoc.invalid/ScoDoc -e EVALIO_SCODOC_DEPT=TEST \
		-e EVALIO_SCODOC_USERNAME=test -e EVALIO_SCODOC_PASSWORD="$(rand 16)" \
		"$api_image" >/dev/null
	# Groupe de santé « restore » (db seul) : vérifie que l'API parle bien à la base RESTAURÉE. L'état global
	# /actuator/health peut être DOWN ici sans que ce soit un défaut de la sauvegarde : le réseau est coupé, donc
	# l'indicateur ScoDoc est DOWN. On l'affiche à titre d'information.
	healthy=0
	for _ in $(seq 1 120); do
		if docker exec "$api" wget -q -O /dev/null http://127.0.0.1:8081/actuator/health/restore 2>/dev/null; then
			healthy=1
			break
		fi
		[[ $(docker inspect -f '{{.State.Running}}' "$api") == true ]] || break
		sleep 2
	done
	if [[ $healthy -ne 1 ]]; then
		docker logs --tail 30 "$api" >&2 || true
		die "l'API n'est pas en bonne santé sur la base restaurée (journaux ci-dessus)"
	fi
	docker exec "$api" wget -q -O /dev/null http://127.0.0.1:8081/actuator/health/readiness ||
		die "l'API est démarrée mais /actuator/health/readiness n'est pas UP"
	overall=$(docker exec "$api" wget -S -q -O /dev/null http://127.0.0.1:8081/actuator/health 2>&1 | awk '/HTTP\//{print $2; exit}' || true)
	log "/actuator/health = HTTP ${overall:-?} (503 attendu : ScoDoc injoignable, réseau coupé) ; santé de la base restaurée et readiness = UP"
	phase "API démarrée sur la base restaurée"
fi

log "OK : restauration réussie en $(($(date +%s) - t0)) s au total"
