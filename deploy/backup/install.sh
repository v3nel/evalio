#!/usr/bin/env bash
# Installe la sauvegarde quotidienne sur le serveur (à lancer UNE fois, en root, depuis le clone /opt/evalio) :
#   sudo /opt/evalio/deploy/backup/install.sh
# Idempotent : relancer après une évolution de backup.sh pour mettre à jour la copie installée.
#
#   - paquets : age, rclone, cron, curl (Debian 12+ / Ubuntu 24.04+ ; sur une version plus ancienne, installer age et
#     rclone depuis leurs versions officielles) ;
#   - /usr/local/bin/evalio-backup : copie de backup.sh PROPRIÉTÉ DE ROOT (comme evalio-deploy) : un « git checkout »
#     de rollback vers un tag antérieur à cette fonctionnalité ne la fait pas disparaître, et le compte evalio ne
#     peut pas la modifier ;
#   - /etc/cron.d/evalio-backup : exécution tous les jours à 2 h 17 sous le compte « evalio » ;
#   - le dossier de sauvegardes (700, evalio).
# Ce script ne crée AUCUNE clé et ne configure ni le destinataire age ni rclone : voir docs/exploitation/sauvegarde.md.
set -euo pipefail

deploy_user=evalio
backup_dir=${EVALIO_BACKUP_DIR:-/var/backups/evalio}
script_dir=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)

log() { printf '[evalio-backup-install] %s\n' "$*"; }
die() { printf '[evalio-backup-install] ERREUR : %s\n' "$*" >&2; exit 1; }

[[ $EUID -eq 0 ]] || die "à lancer en root (sudo)"
id "$deploy_user" >/dev/null 2>&1 || die "l'utilisateur $deploy_user n'existe pas (lancer deploy/server/bootstrap.sh d'abord)"

log "Paquets : age, rclone, cron, curl"
export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq age rclone cron curl >/dev/null

install -d -m 0700 -o "$deploy_user" -g "$deploy_user" "$backup_dir"
install -m 0755 -o root -g root "$script_dir/backup.sh" /usr/local/bin/evalio-backup
install -m 0644 -o root -g root "$script_dir/evalio-backup.cron" /etc/cron.d/evalio-backup
log "Installé : /usr/local/bin/evalio-backup et /etc/cron.d/evalio-backup (tous les jours à 2 h 17)"

cat <<MSG

Reste à faire à la main (voir docs/exploitation/sauvegarde.md, sections 2 et 3) :
  1. générer la paire de clés age HORS du serveur et ne déposer ici que la clé publique :
     EVALIO_BACKUP_AGE_RECIPIENT=age1... dans /opt/evalio/.env.prod ;
  2. créer le bucket dans l'UE et configurer rclone pour $deploy_user (sudo -iu $deploy_user rclone config), puis
     EVALIO_BACKUP_RCLONE_REMOTE=<remote>:<bucket>/<dossier> dans .env.prod ;
  3. tester : sudo -iu $deploy_user evalio-backup
MSG
