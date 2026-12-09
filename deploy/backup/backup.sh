#!/usr/bin/env bash
# Sauvegarde quotidienne chiffrée de la base PostgreSQL d'Evalio. Installée par install.sh dans
# /usr/local/bin/evalio-backup (propriété de root), lancée chaque nuit par /etc/cron.d/evalio-backup et à la main
# avant une migration Flyway (docs/exploitation/sauvegarde.md).
#
#   pg_dump -Fc (dans le conteneur db)  ->  age -r <clé PUBLIQUE>  ->  /var/backups/evalio/evalio-AAAA-MM-JJ-HHMM.dump.age
#                                                                  ->  rclone copyto <stockage objet UE>
#   puis purge des sauvegardes de plus de 30 jours, en local ET sur le stockage distant.
#
# Le dump est chiffré À LA VOLÉE (tube) : aucun fichier en clair n'est écrit sur le disque du serveur. Seule la clé
# PUBLIQUE age est sur le serveur ; la clé privée (déchiffrement) reste hors serveur : voir docs/exploitation/sauvegarde.md.
#
# Configuration : variables d'environnement, ou à défaut lignes « NOM=valeur » de .env.prod (lues avec grep, jamais
# « sourcées » : un .env.prod n'est pas du shell). Seules les variables EVALIO_BACKUP_* et EVALIO_ALERT_* y sont lues.
#   EVALIO_BACKUP_AGE_RECIPIENT         clé publique age (age1...). Obligatoire (ou le fichier ci-dessous).
#   EVALIO_BACKUP_AGE_RECIPIENTS_FILE   fichier de destinataires age (un par ligne), pour plusieurs clés (rotation, secours).
#   EVALIO_BACKUP_RCLONE_REMOTE         « remote:bucket/dossier » rclone (stockage objet DANS L'UE). Vide = pas de copie
#                                       hors serveur (avertissement bruyant : la sauvegarde ne protège alors pas d'une perte du serveur).
#   EVALIO_BACKUP_RETENTION_DAYS        durée de conservation, 30 par défaut (politique RGPD : ne pas l'allonger).
#   EVALIO_BACKUP_MIN_BYTES             taille minimale d'une sauvegarde valide, 10240 par défaut.
#   EVALIO_ALERT_WEBHOOK_URL            facultatif : POST JSON en cas d'échec (aucune donnée personnelle dans le message).
# Chemins (surchargeables, utile pour les tests) :
#   EVALIO_APP_DIR (/opt/evalio), EVALIO_ENV_FILE ($app_dir/.env.prod), EVALIO_COMPOSE_FILE ($app_dir/compose.prod.yaml),
#   EVALIO_DB_SERVICE (db), EVALIO_BACKUP_DIR (/var/backups/evalio : le même dossier que lit deploy/server/deploy.sh).
# Accès rclone : fichier de configuration du compte qui lance le script (~/.config/rclone/rclone.conf, 600) ou
# variables RCLONE_CONFIG_*, jamais dans le dépôt.
#
# Codes de sortie : 0 succès ; 1 échec de la sauvegarde ; 2 configuration invalide ; 3 sauvegarde locale faite mais
# copie ou purge distante en échec (à traiter : sans copie distante, la panne du serveur emporte aussi les sauvegardes).
set -euo pipefail
umask 077

app_dir=${EVALIO_APP_DIR:-/opt/evalio}
env_file=${EVALIO_ENV_FILE:-$app_dir/.env.prod}
compose_file=${EVALIO_COMPOSE_FILE:-$app_dir/compose.prod.yaml}
db_service=${EVALIO_DB_SERVICE:-db}
backup_dir=${EVALIO_BACKUP_DIR:-/var/backups/evalio}

step=init
log() { printf '[evalio-backup] %s\n' "$*"; }
warn() { printf '[evalio-backup] AVERTISSEMENT : %s\n' "$*" >&2; }

# Valeur d'une variable : environnement d'abord, sinon dernière ligne « NOM=valeur » de .env.prod (liste blanche de
# préfixes, voir l'en-tête). Ne l'affiche jamais.
cfg() {
	local name=$1 default=${2:-} value=${!1:-}
	if [[ -z $value && -f $env_file ]]; then
		value=$(grep -E "^${name}=" "$env_file" | tail -n 1 | cut -d= -f2- || true)
	fi
	printf '%s' "${value:-$default}"
}

recipient=$(cfg EVALIO_BACKUP_AGE_RECIPIENT)
recipients_file=$(cfg EVALIO_BACKUP_AGE_RECIPIENTS_FILE)
remote=$(cfg EVALIO_BACKUP_RCLONE_REMOTE)
days=$(cfg EVALIO_BACKUP_RETENTION_DAYS 30)
min_bytes=$(cfg EVALIO_BACKUP_MIN_BYTES 10240)
webhook=$(cfg EVALIO_ALERT_WEBHOOK_URL)

# Signale un échec (facultatif) : un POST JSON simple. Aucune donnée personnelle : seulement l'étape, le code de sortie
# et le nom de la machine. Le webhook lui-même est un secret : jamais journalisé. Sa propre panne n'est pas fatale.
alert() {
	local code=$1 text host
	[[ -n $webhook ]] || return 0
	host=$(hostname 2>/dev/null || echo inconnu)
	text="Evalio : sauvegarde en échec (étape $step, code $code) sur $host"
	curl -fsS -m 10 -H 'Content-Type: application/json' \
		-d "{\"source\":\"evalio-backup\",\"status\":\"failure\",\"step\":\"$step\",\"exit_code\":$code,\"host\":\"$host\",\"text\":\"$text\"}" \
		"$webhook" >/dev/null 2>&1 || warn "alerte non envoyée (webhook injoignable)"
}

tmp=
on_exit() {
	local code=$?
	[[ -z $tmp ]] || rm -f -- "$tmp"
	if [[ $code -ne 0 ]]; then
		warn "ÉCHEC à l'étape « $step » (code $code)"
		alert "$code"
	fi
}
trap on_exit EXIT

die() { warn "$1"; exit "${2:-1}"; }

# --- Configuration ---
step=configuration
[[ $days =~ ^[0-9]+$ && $days -ge 1 ]] || die "EVALIO_BACKUP_RETENTION_DAYS doit être un entier >= 1" 2
[[ $min_bytes =~ ^[0-9]+$ ]] || die "EVALIO_BACKUP_MIN_BYTES doit être un entier" 2
if [[ -z $recipient && -z $recipients_file ]]; then
	die "aucune clé publique age : renseigner EVALIO_BACKUP_AGE_RECIPIENT (ou EVALIO_BACKUP_AGE_RECIPIENTS_FILE). Jamais de sauvegarde en clair." 2
fi
if [[ -n $recipient && ! $recipient =~ ^age1[a-z0-9]+$ ]]; then
	die "EVALIO_BACKUP_AGE_RECIPIENT n'est pas une clé publique age (age1...). Ne jamais mettre la clé privée (AGE-SECRET-KEY-...) sur le serveur." 2
fi
if [[ -n $recipients_file && ! -f $recipients_file ]]; then
	die "EVALIO_BACKUP_AGE_RECIPIENTS_FILE introuvable" 2
fi
if [[ -n $recipients_file ]] && grep -q 'AGE-SECRET-KEY-' "$recipients_file"; then
	die "le fichier de destinataires contient une clé PRIVÉE : la retirer du serveur" 2
fi
for cmd in docker age flock; do
	command -v "$cmd" >/dev/null || die "commande introuvable : $cmd" 2
done
if [[ -n $remote ]]; then
	command -v rclone >/dev/null || die "commande introuvable : rclone (EVALIO_BACKUP_RCLONE_REMOTE est renseigné)" 2
fi
[[ -f $compose_file ]] || die "$compose_file introuvable" 2
[[ -d $backup_dir ]] || die "$backup_dir introuvable (lancer install.sh ou bootstrap.sh)" 2

# Un seul run à la fois (cron + sauvegarde manuelle avant migration). Descripteur 8 : le 9 est celui de deploy.sh.
step=verrou
exec 8>"$backup_dir/.backup.lock"
flock -n 8 || die "une autre sauvegarde est en cours" 1

compose=(docker compose -f "$compose_file")
[[ -f $env_file ]] && compose=(docker compose --env-file "$env_file" -f "$compose_file")

age_args=()
[[ -z $recipient ]] || age_args+=(-r "$recipient")
[[ -z $recipients_file ]] || age_args+=(-R "$recipients_file")

stamp=$(date +%F-%H%M)
name=evalio-$stamp.dump.age
final=$backup_dir/$name
tmp=$backup_dir/.$name.part # ne correspond pas à « *.dump.age » : deploy.sh ne le prend pas pour une sauvegarde

# --- 1. Dump + chiffrement à la volée ---
# Les identifiants Postgres sont ceux du conteneur (POSTGRES_USER / POSTGRES_DB), connexion par socket local : aucun
# mot de passe sur la ligne de commande ni dans l'environnement de l'hôte. « pipefail » : un pg_dump en échec fait échouer le tube.
step=dump
log "dump de la base (service $db_service) chiffré vers $name"
# shellcheck disable=SC2016 # volontaire : $POSTGRES_* doivent être développées DANS le conteneur, pas sur l'hôte
"${compose[@]}" exec -T "$db_service" sh -c 'exec pg_dump -U "$POSTGRES_USER" -Fc "$POSTGRES_DB"' | age "${age_args[@]}" -o "$tmp"

step=verification
size=$(wc -c <"$tmp" | tr -d ' ')
if [[ $size -lt $min_bytes ]]; then
	die "sauvegarde suspecte : $size octets (minimum $min_bytes)" 1
fi
# Un fichier age commence par « age-encryption.org/v1 » : on s'assure qu'on n'a pas écrit autre chose.
[[ $(head -c 21 "$tmp") == age-encryption.org/v1 ]] || die "la sortie n'est pas un fichier age" 1
mv -f -- "$tmp" "$final"
tmp=
log "sauvegarde locale écrite : $name ($size octets)"

rc=0

# --- 2. Copie hors serveur ---
step=copie-distante
if [[ -z $remote ]]; then
	warn "EVALIO_BACKUP_RCLONE_REMOTE n'est pas renseigné : AUCUNE COPIE HORS SERVEUR. Une panne ou la perte du serveur emporte aussi cette sauvegarde."
else
	log "copie vers le stockage distant"
	if rclone copyto --retries 3 --low-level-retries 5 "$final" "$remote/$name"; then
		log "copie distante terminée"
	else
		warn "la copie vers le stockage distant a échoué (la sauvegarde locale est conservée)"
		rc=3
	fi
fi

# --- 3. Rétention : local ET distant. N'a lieu qu'après une sauvegarde réussie (jamais de purge « à vide »). ---
step=purge
# Une sauvegarde est supprimée dès qu'elle a $days jours, à 1 h près (le run de la nuit suivante démarre quelques
# secondes AVANT la fin de l'écriture du fichier de la veille : sans cette marge, « 30 jours » deviendrait 31 et la
# sauvegarde du 20 août survivrait jusqu'au 20 septembre au lieu de disparaître le 19).
age_min=$((days * 1440 - 60))
log "purge des sauvegardes de $days jours et plus"
# Sauvegardes chiffrées : par date de modification. Un « .dump » en clair (ancienne sauvegarde manuelle d'avant
# migration) ne doit pas traîner : supprimé au bout d'un jour.
find "$backup_dir" -maxdepth 1 -type f -name 'evalio-*.dump.age' -mmin +"$age_min" -print -delete | sed 's/^/[evalio-backup] supprimé : /' || true
find "$backup_dir" -maxdepth 1 -type f -name 'evalio-*.dump' -mtime +1 -print -delete | sed 's/^/[evalio-backup] supprimé (en clair) : /' || true
if [[ -n $remote ]]; then
	if ! rclone delete "$remote" --min-age "${age_min}m" --include 'evalio-*.dump.age'; then
		warn "la purge distante a échoué : des sauvegardes de $days jours et plus peuvent subsister"
		rc=3
	fi
fi

if [[ $rc -ne 0 ]]; then
	exit "$rc"
fi
step=termine
log "terminé"
