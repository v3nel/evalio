#!/usr/bin/env bash
# Alertes serveur d'Evalio (VEN-300) : à lancer toutes les 15 minutes par cron, en tant qu'utilisateur « evalio ».
#
#   deploy/monitoring/check-host.sh            # voir docs/exploitation/supervision.md pour l'installation
#
# Contrôles (chacun a sa propre alerte) :
#   1. disque : occupation > EVALIO_DISK_THRESHOLD % (80) de « / » et de /var/lib/docker (deux chemins sur le même
#      système de fichiers = une seule alerte) ;
#   2. sauvegarde : le fichier evalio-*.dump.age (VEN-299) le plus récent de /var/backups/evalio a plus de
#      EVALIO_BACKUP_MAX_AGE_HOURS heures (26 : une sauvegarde quotidienne + marge), ou n'existe pas, ou est vide ;
#   3. facultatif (EVALIO_CHECK_API_CONTAINER=1) : le conteneur « api » du projet compose « evalio » ne tourne pas.
#
# Alerte : POST JSON sur EVALIO_ALERT_WEBHOOK_URL (même variable que les scripts de sauvegarde de VEN-299 ; lue dans
# l'environnement, sinon dans EVALIO_ENV_FILE, /opt/evalio/.env.prod). Sans URL, l'alerte va seulement sur stderr et
# dans syslog (logger). Le corps ne contient AUCUNE donnée personnelle : un texte (« text » et « content », pour que
# Slack, Mattermost, Discord… l'affichent), le nom court de la machine, la clé de l'alerte et « firing » / « resolved ».
#
# Idempotent et sans spam : un fichier d'état par alerte (EVALIO_STATE_DIR) ; une alerte active n'est renvoyée que
# toutes les EVALIO_ALERT_REPEAT_HOURS heures (6), et un message « resolved » part une fois, au retour à la normale.
# Si l'envoi échoue, l'état n'est pas écrit : le prochain passage réessaie.
#
# Code de sortie : 0 si tout va bien, 1 si au moins une alerte est active (le cron peut ainsi aussi prévenir par
# mail), 2 si un envoi a échoué.
#
# Variables facultatives : EVALIO_DISK_THRESHOLD, EVALIO_DISK_PATHS, EVALIO_BACKUP_DIR, EVALIO_BACKUP_MAX_AGE_HOURS,
# EVALIO_CHECK_API_CONTAINER, EVALIO_ALERT_REPEAT_HOURS, EVALIO_STATE_DIR, EVALIO_ENV_FILE, EVALIO_ALERT_WEBHOOK_URL.
set -euo pipefail

disk_threshold=${EVALIO_DISK_THRESHOLD:-80}
disk_paths=${EVALIO_DISK_PATHS:-"/ /var/lib/docker"}
backup_dir=${EVALIO_BACKUP_DIR:-/var/backups/evalio}
backup_max_age_hours=${EVALIO_BACKUP_MAX_AGE_HOURS:-26}
check_api_container=${EVALIO_CHECK_API_CONTAINER:-0}
repeat_hours=${EVALIO_ALERT_REPEAT_HOURS:-6}
env_file=${EVALIO_ENV_FILE:-/opt/evalio/.env.prod}
state_dir=${EVALIO_STATE_DIR:-${XDG_STATE_HOME:-${HOME:-/tmp}/.local/state}/evalio-monitoring}

for n in disk_threshold backup_max_age_hours repeat_hours; do
	[[ ${!n} =~ ^[0-9]+$ ]] || { echo "check-host : $n doit être un entier (reçu « ${!n} »)" >&2; exit 64; }
done

# URL du webhook : environnement d'abord ; sinon la ligne EVALIO_ALERT_WEBHOOK_URL=… de .env.prod, lue sans jamais
# exécuter le fichier (pas de « source »).
webhook=${EVALIO_ALERT_WEBHOOK_URL:-}
if [[ -z $webhook && -r $env_file ]]; then
	webhook=$(grep -E '^EVALIO_ALERT_WEBHOOK_URL=' "$env_file" | tail -n1 | cut -d= -f2- || true)
fi
if [[ -n $webhook && ! $webhook =~ ^https?://[^[:space:]\"]+$ ]]; then
	echo "check-host : EVALIO_ALERT_WEBHOOK_URL n'est pas une URL http(s) valide (ignorée)" >&2
	webhook=
fi

host=$(hostname -s 2>/dev/null || echo serveur)
now=$(date +%s)
mkdir -p "$state_dir"
chmod 700 "$state_dir"

# Un seul passage à la fois (flock absent hors Linux : sans verrou, tant pis).
if command -v flock >/dev/null 2>&1; then
	exec 9>"$state_dir/.lock"
	flock -n 9 || exit 0
fi

problems=0
send_failures=0
tmp=$(mktemp)
trap 'rm -f "$tmp"' EXIT

json_escape() { printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' | tr -d '\000-\037'; }

# send <clé> <firing|resolved> <message> : 0 si le message est parti (ou n'a nulle part où partir).
send() {
	local key=$1 status=$2 message=$3 text
	text=$(json_escape "[evalio] $message")
	echo "check-host : $status $key : $message" >&2
	command -v logger >/dev/null 2>&1 && logger -t evalio-check-host "$status $key : $message" || true
	[[ -n $webhook ]] || return 0
	printf '{"text":"%s","content":"%s","source":"evalio-check-host","host":"%s","alert":"%s","status":"%s"}\n' \
		"$text" "$text" "$(json_escape "$host")" "$(json_escape "$key")" "$status" >"$tmp"
	# L'URL passe par la configuration de curl lue sur stdin : elle contient un secret et n'a pas à figurer dans « ps ».
	printf 'url = "%s"\n' "$webhook" | curl --silent --show-error --fail --max-time 10 --retry 2 \
		--header 'Content-Type: application/json' --data-binary "@$tmp" --config - >/dev/null
}

state_file() { printf '%s/%s.state' "$state_dir" "$(printf '%s' "$1" | tr -c 'A-Za-z0-9._-' '_')"; }

# fail <clé> <message> : alerte active (envoyée la première fois, puis au plus toutes les repeat_hours heures).
fail() {
	local key=$1 message=$2 file last=0
	problems=$((problems + 1))
	file=$(state_file "$key")
	[[ -f $file ]] && last=$(cat "$file" 2>/dev/null || echo 0)
	[[ $last =~ ^[0-9]+$ ]] || last=0
	if [[ $last -gt 0 && $((now - last)) -lt $((repeat_hours * 3600)) ]]; then
		echo "check-host : $key toujours en alerte (déjà signalée, prochain rappel dans $((repeat_hours - (now - last) / 3600)) h au plus)" >&2
		return 0
	fi
	if send "$key" firing "$message"; then
		printf '%s\n' "$now" >"$file"
	else
		echo "check-host : envoi de l'alerte $key impossible, nouvel essai au prochain passage" >&2
		send_failures=$((send_failures + 1))
	fi
}

# ok <clé> <message> : retour à la normale ; « resolved » n'est envoyé que si une alerte avait été signalée.
ok() {
	local key=$1 message=$2 file
	file=$(state_file "$key")
	[[ -f $file ]] || return 0
	if send "$key" resolved "$message"; then
		rm -f "$file"
	else
		send_failures=$((send_failures + 1))
	fi
}

# --- 1. Disque ---
seen_mounts="|"
for path in $disk_paths; do
	if [[ ! -d $path ]]; then
		echo "check-host : $path absent, ignoré" >&2
		continue
	fi
	# df -P : une ligne par système de fichiers, colonnes 5 (occupation) et 6 (point de montage).
	read -r used mount < <(df -P "$path" | awk 'NR==2 {gsub("%", "", $5); print $5, $6}')
	[[ ${used:-} =~ ^[0-9]+$ ]] || { echo "check-host : occupation de $path illisible, ignorée" >&2; continue; }
	[[ $seen_mounts != *"|$mount|"* ]] || continue
	seen_mounts+="$mount|"
	if ((used > disk_threshold)); then
		fail "disk:$mount" "disque $mount à $used % (seuil $disk_threshold %) sur $host"
	else
		ok "disk:$mount" "disque $mount revenu à $used % (seuil $disk_threshold %) sur $host"
	fi
done

# --- 2. Sauvegarde du jour (VEN-299 : evalio-AAAA-MM-JJ.dump.age) ---
if [[ ! -d $backup_dir || ! -r $backup_dir ]]; then
	fail backup "répertoire de sauvegardes $backup_dir introuvable ou illisible sur $host"
else
	# find -mmin et -size sont portables (pas de -printf GNU) ; un fichier vide n'est pas une sauvegarde.
	recent=$(find "$backup_dir" -maxdepth 1 -type f -name 'evalio-*.dump.age' -size +0c -mmin "-$((backup_max_age_hours * 60))" -print -quit)
	if [[ -n $recent ]]; then
		ok backup "sauvegarde de $host de nouveau à jour (moins de $backup_max_age_hours h)"
	elif [[ -n $(find "$backup_dir" -maxdepth 1 -type f -name 'evalio-*.dump.age' -print -quit) ]]; then
		fail backup "aucune sauvegarde de moins de $backup_max_age_hours h dans $backup_dir sur $host (sauvegarde du jour manquante ou vide)"
	else
		fail backup "aucune sauvegarde evalio-*.dump.age dans $backup_dir sur $host"
	fi
fi

# --- 3. Conteneur api (facultatif) ---
if [[ $check_api_container == 1 ]]; then
	running=$(docker ps --quiet --filter label=com.docker.compose.project=evalio \
		--filter label=com.docker.compose.service=api --filter status=running 2>/dev/null || echo error)
	if [[ -z $running || $running == error ]]; then
		fail container-api "conteneur api arrêté (ou Docker injoignable) sur $host"
	else
		ok container-api "conteneur api de nouveau en marche sur $host"
	fi
fi

if ((send_failures > 0)); then exit 2; fi
if ((problems > 0)); then exit 1; fi
echo "check-host : tout est normal" >&2
