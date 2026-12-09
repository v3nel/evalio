#!/usr/bin/env bash
# Prépare un serveur Debian / Ubuntu vierge pour Evalio : durcissement + Docker + utilisateur et dossier de déploiement.
# À lancer À LA MAIN par l'opérateur, en root, sur le serveur : la CI ne l'exécute jamais.
#
#   sudo ./deploy/server/bootstrap.sh --admin-user alice [--deploy-pubkey-file ci_deploy.pub] [options]
#
# Options :
#   --admin-user NOM        (obligatoire) compte d'administration, avec sudo et une clé SSH déjà installée. Garde-fou
#                           anti-blocage : sans clé dans son authorized_keys, l'authentification par mot de passe
#                           n'est pas coupée et le script s'arrête.
#   --deploy-user NOM       utilisateur dédié au déploiement et propriétaire de .env.prod (défaut : evalio)
#   --app-dir CHEMIN        dossier de l'application (défaut : /opt/evalio)
#   --repo-url URL          dépôt à cloner dans --app-dir (défaut : https://github.com/v3nel/evalio.git)
#   --deploy-pubkey-file F  clé PUBLIQUE SSH du déploiement GitHub Actions : installée avec la commande forcée
#                           evalio-deploy (voir docs/exploitation/deploiement.md). Sans elle, la ligne à installer
#                           est affichée à la fin.
#   -h, --help              cette aide
#
# Idempotent : relançable sans effet de bord (chaque étape ne change que ce qui diffère). Ne touche jamais aux
# secrets : .env.prod n'est créé (modèle, droits 600) que s'il n'existe pas, et jamais écrasé.
# Ce qui est fait : unattended-upgrades, SSH par clé uniquement, ufw (SSH, 80, 443), fail2ban sur SSH, Docker + Compose
# (dépôt apt officiel), utilisateur de déploiement, clone du dépôt, installation de /usr/local/bin/evalio-deploy.
set -euo pipefail

admin_user=""
deploy_user=evalio
app_dir=/opt/evalio
repo_url=https://github.com/v3nel/evalio.git
deploy_pubkey_file=""
backup_dir=/var/backups/evalio

log() { printf '\033[1m==> %s\033[0m\n' "$*"; }
die() { printf 'ERREUR : %s\n' "$*" >&2; exit 1; }
usage() { sed -n '2,/^set -euo/p' "${BASH_SOURCE[0]}" | sed '$d' | sed 's/^# \{0,1\}//'; }

while [[ $# -gt 0 ]]; do
	case $1 in
		--admin-user) admin_user=${2:?--admin-user attend une valeur}; shift 2 ;;
		--deploy-user) deploy_user=${2:?--deploy-user attend une valeur}; shift 2 ;;
		--app-dir) app_dir=${2:?--app-dir attend une valeur}; shift 2 ;;
		--repo-url) repo_url=${2:?--repo-url attend une valeur}; shift 2 ;;
		--deploy-pubkey-file) deploy_pubkey_file=${2:?--deploy-pubkey-file attend une valeur}; shift 2 ;;
		-h | --help) usage; exit 0 ;;
		*) die "option inconnue : $1 (voir --help)" ;;
	esac
done

[[ $EUID -eq 0 ]] || die "à lancer en root (sudo)"
[[ -n $admin_user ]] || die "--admin-user est obligatoire (voir --help)"
[[ $admin_user != root ]] || die "--admin-user doit être un compte non root (PermitRootLogin va être coupé)"
[[ $deploy_user =~ ^[a-z][a-z0-9_-]*$ ]] || die "--deploy-user invalide"
[[ $app_dir == /* ]] || die "--app-dir doit être un chemin absolu"
[[ -r /etc/os-release ]] || die "/etc/os-release introuvable"
# shellcheck disable=SC1091
. /etc/os-release
case ${ID:-} in
	debian | ubuntu) ;;
	*) die "Debian ou Ubuntu uniquement (détecté : ${ID:-inconnu})" ;;
esac
codename=${UBUNTU_CODENAME:-${VERSION_CODENAME:-}}
[[ -n $codename ]] || die "nom de code de la distribution introuvable"

script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
[[ -f $script_dir/deploy.sh ]] || die "deploy.sh introuvable à côté de bootstrap.sh"

# Écrit stdin dans $1 (mode $2) seulement si le contenu diffère ; code 0 = modifié, 1 = déjà à jour.
write_file() {
	local path=$1 mode=$2 tmp
	tmp=$(mktemp)
	cat >"$tmp"
	if [[ -f $path ]] && cmp -s "$tmp" "$path"; then
		rm -f "$tmp"
		return 1
	fi
	install -D -m "$mode" "$tmp" "$path"
	rm -f "$tmp"
	return 0
}

export DEBIAN_FRONTEND=noninteractive

# --- 1. Paquets de base et mises à jour de sécurité automatiques ---
log "Paquets de base"
apt-get update -qq
apt-get install -y -qq unattended-upgrades apt-listchanges ufw fail2ban git curl ca-certificates gnupg openssl >/dev/null

log "unattended-upgrades"
write_file /etc/apt/apt.conf.d/20auto-upgrades 644 <<'CONF' || true
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
CONF
# Sans redémarrage automatique : un reboot coupe le service. Un redémarrage manuel est signalé par /var/run/reboot-required.
write_file /etc/apt/apt.conf.d/52evalio-unattended 644 <<'CONF' || true
Unattended-Upgrade::Remove-Unused-Dependencies "true";
Unattended-Upgrade::Automatic-Reboot "false";
CONF
systemctl enable --now unattended-upgrades >/dev/null 2>&1 || true

# --- 2. SSH par clé uniquement ---
log "SSH : clé uniquement, pas de root"
admin_home=$(getent passwd "$admin_user" | cut -d: -f6) || true
[[ -n ${admin_home:-} ]] || die "le compte $admin_user n'existe pas"
if [[ ! -s $admin_home/.ssh/authorized_keys ]]; then
	die "$admin_home/.ssh/authorized_keys est absent ou vide : installer d'abord une clé SSH pour $admin_user (sinon tu perds l'accès au serveur)"
fi
admin_groups=$(id -nG "$admin_user" | tr ' ' '\n')
grep -qxE 'sudo|wheel|admin' <<<"$admin_groups" || printf 'AVERTISSEMENT : %s n''est pas dans le groupe sudo\n' "$admin_user" >&2

# « 00- » : sshd garde la première valeur lue, ce fichier doit passer avant 50-cloud-init.conf (qui active parfois
# PasswordAuthentication sur les images cloud).
if write_file /etc/ssh/sshd_config.d/00-evalio-hardening.conf 644 <<'CONF'; then
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
PubkeyAuthentication yes
MaxAuthTries 3
LoginGraceTime 30
X11Forwarding no
CONF
	ssh_changed=1
else
	ssh_changed=0
fi
sshd -t || die "configuration sshd invalide, rien n'a été rechargé"
effective=$(sshd -T)
grep -qix 'passwordauthentication no' <<<"$effective" || die "PasswordAuthentication n'est pas à « no » dans la configuration effective de sshd (un autre fichier le force ?)"
grep -qix 'permitrootlogin no' <<<"$effective" || die "PermitRootLogin n'est pas à « no » dans la configuration effective de sshd"
if [[ $ssh_changed -eq 1 ]]; then
	systemctl reload ssh 2>/dev/null || systemctl reload sshd
	log "sshd rechargé. GARDE cette session ouverte et teste une NOUVELLE connexion par clé avant de la fermer."
fi
ssh_port=$(awk '/^port /{print $2; exit}' <<<"$effective")
ssh_port=${ssh_port:-22}

# --- 3. Pare-feu : SSH, 80, 443 seulement ---
log "ufw : $ssh_port, 80, 443"
ufw default deny incoming >/dev/null
ufw default allow outgoing >/dev/null
ufw allow "$ssh_port/tcp" >/dev/null
ufw allow 80/tcp >/dev/null
ufw allow 443/tcp >/dev/null
ufw allow 443/udp >/dev/null # HTTP/3 (publié par compose.prod.yaml) ; sans cela les clients retombent sur TCP
ufw --force enable >/dev/null
# Rappel : Docker contourne ufw pour les ports PUBLIÉS. Seul le service proxy en publie (80/443) ; ne jamais ajouter de
# « ports: » à db ou api dans compose.prod.yaml.

# --- 4. fail2ban sur SSH ---
log "fail2ban (sshd)"
write_file /etc/fail2ban/jail.d/evalio-sshd.local 644 <<CONF || true
[sshd]
enabled = true
port = $ssh_port
backend = systemd
maxretry = 5
findtime = 10m
bantime = 1h
CONF
systemctl enable fail2ban >/dev/null 2>&1 || true
systemctl restart fail2ban

# --- 5. Docker Engine + Compose (dépôt apt officiel) ---
if docker compose version >/dev/null 2>&1; then
	log "Docker et Compose déjà installés"
else
	log "Installation de Docker et du plugin Compose"
	install -m 0755 -d /etc/apt/keyrings
	curl -fsSL "https://download.docker.com/linux/$ID/gpg" -o /etc/apt/keyrings/docker.asc
	fingerprint=$(gpg --show-keys --with-colons /etc/apt/keyrings/docker.asc | awk -F: '/^fpr:/{print $10; exit}')
	[[ $fingerprint == 9DC858229FC7DD38854AE2D88D81803C0EBFCD88 ]] || die "empreinte inattendue de la clé Docker ($fingerprint) : arrêt"
	chmod a+r /etc/apt/keyrings/docker.asc
	write_file /etc/apt/sources.list.d/docker.sources 644 <<CONF || true
Types: deb
URIs: https://download.docker.com/linux/$ID
Suites: $codename
Components: stable
Architectures: $(dpkg --print-architecture)
Signed-By: /etc/apt/keyrings/docker.asc
CONF
	apt-get update -qq
	apt-get install -y -qq docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin >/dev/null
fi
systemctl enable --now docker >/dev/null 2>&1

# --- 6. Utilisateur de déploiement, dossiers, clone ---
log "Utilisateur $deploy_user, $app_dir, $backup_dir"
if ! id "$deploy_user" >/dev/null 2>&1; then
	# Shell bash (et non nologin) : la commande forcée de la clé de déploiement passe par le shell de l'utilisateur.
	# Mot de passe verrouillé : accès par clé SSH uniquement.
	useradd --create-home --shell /bin/bash --comment "Evalio deploy" "$deploy_user"
	passwd -l "$deploy_user" >/dev/null
fi
# Le groupe docker équivaut à root sur la machine : voir « Modèle de menace » dans docs/exploitation/deploiement.md.
usermod -aG docker "$deploy_user"
install -d -m 0750 -o "$deploy_user" -g "$deploy_user" "$app_dir"
install -d -m 0700 -o "$deploy_user" -g "$deploy_user" "$backup_dir"

if [[ ! -d $app_dir/.git ]]; then
	if [[ -n $(ls -A "$app_dir") ]]; then
		die "$app_dir n'est pas vide et n'est pas un clone git : le vider ou choisir un autre --app-dir"
	fi
	log "Clone de $repo_url"
	runuser -u "$deploy_user" -- git clone --quiet "$repo_url" "$app_dir"
fi

# Modèle de .env.prod : créé s'il n'existe pas, jamais écrasé. Il contient des CHANGE_ME : deploy.sh refuse de
# démarrer tant que l'opérateur ne les a pas remplacés.
if [[ ! -e $app_dir/.env.prod ]]; then
	install -m 0600 -o "$deploy_user" -g "$deploy_user" "$app_dir/deploy/.env.prod.example" "$app_dir/.env.prod"
	log "$app_dir/.env.prod créé depuis le modèle (droits 600) : à renseigner"
fi

# Script de déploiement : copie propriété de root, non modifiable par l'utilisateur de déploiement ni par un « git
# checkout ». Relancer bootstrap.sh après une évolution de deploy/server/deploy.sh pour la mettre à jour.
install -m 0755 -o root -g root "$script_dir/deploy.sh" /usr/local/bin/evalio-deploy

# --- 7. Clé SSH de déploiement (GitHub Actions), limitée à evalio-deploy ---
options='command="/usr/local/bin/evalio-deploy",restrict'
deploy_home=$(getent passwd "$deploy_user" | cut -d: -f6)
if [[ -n $deploy_pubkey_file ]]; then
	[[ -r $deploy_pubkey_file ]] || die "clé publique illisible : $deploy_pubkey_file"
	pubkey=$(head -n1 "$deploy_pubkey_file")
	[[ $pubkey =~ ^(ssh-ed25519|ssh-rsa|ecdsa-sha2-[a-z0-9]+)[[:space:]][A-Za-z0-9+/=]+([[:space:]].*)?$ ]] || die "$deploy_pubkey_file n'est pas une clé publique SSH (une seule ligne « ssh-ed25519 AAAA… »)"
	install -d -m 0700 -o "$deploy_user" -g "$deploy_user" "$deploy_home/.ssh"
	line="$options $pubkey"
	if ! grep -qxF "$line" "$deploy_home/.ssh/authorized_keys" 2>/dev/null; then
		printf '%s\n' "$line" >>"$deploy_home/.ssh/authorized_keys"
		chown "$deploy_user:$deploy_user" "$deploy_home/.ssh/authorized_keys"
		chmod 600 "$deploy_home/.ssh/authorized_keys"
		log "Clé de déploiement installée pour $deploy_user (commande forcée evalio-deploy)"
	fi
fi

cat <<MSG

Terminé. Suite (docs/exploitation/deploiement.md) :
  1. Tester une NOUVELLE connexion SSH par clé avec $admin_user, puis fermer l'ancienne session.
  2. Renseigner $app_dir/.env.prod (utilisateur $deploy_user, droits 600) : générer chaque secret avec « openssl rand -base64 32 ».
  3. Déployer un tag : sudo -iu $deploy_user evalio-deploy v1.0.0
MSG
if [[ -z $deploy_pubkey_file ]]; then
	cat <<MSG
  4. Déploiement par GitHub Actions : ajouter à $deploy_home/.ssh/authorized_keys, sur UNE ligne, la clé publique du déploiement :
     $options ssh-ed25519 AAAA... evalio-deploy
MSG
fi
