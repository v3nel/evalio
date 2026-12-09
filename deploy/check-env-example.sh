#!/usr/bin/env bash
# Garde-fou : deploy/.env.prod.example doit rester aligné sur ce que le backend lit en production.
#
#   deploy/check-env-example.sh [example [compose [yml...]]]
#
# Par défaut : deploy/.env.prod.example, compose.prod.yaml, application.yml et application-prod.yml du backend.
# Lancé par la CI (.github/workflows/deploy-config.yml). Pur shell (grep/sed/sort), sans dépendance.
#
# ERREURS (code de sortie 1) :
#   1. une ${VAR} SANS valeur par défaut dans les yml (donc obligatoire : le démarrage échoue sans elle) n'est ni
#      dans l'exemple (ligne active « VAR=… »), ni fournie par compose.prod.yaml (ex. DB_URL, DB_USER, DB_PASSWORD) ;
#   2. une variable de l'exemple est définie deux fois ;
#   3. une variable dont le nom évoque un secret (PASSWORD, KEY, SALT, SECRET, TOKEN) a une valeur autre que vide ou
#      « CHANGE_ME… » : l'exemple ne doit contenir aucun secret réel.
# AVERTISSEMENTS (sans échec) :
#   - une variable de l'exemple que ni les yml ni compose.prod.yaml ne lisent (faute de frappe, ou variable d'une
#     branche pas encore fusionnée) ;
#   - une ${VAR:défaut} des yml qui n'est pas mentionnée, même en commentaire, dans l'exemple.
set -euo pipefail

root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)
example=${1:-$root/deploy/.env.prod.example}
compose=${2:-$root/compose.prod.yaml}
shift 2 2>/dev/null || shift $# 2>/dev/null || true
if [[ $# -gt 0 ]]; then
	ymls=("$@")
else
	ymls=("$root/backend/src/main/resources/application.yml" "$root/backend/src/main/resources/application-prod.yml")
fi

for f in "$example" "$compose" "${ymls[@]}"; do
	[[ -f $f ]] || { echo "Fichier introuvable : $f" >&2; exit 2; }
done

errors=0
err() { echo "ERREUR : $*" >&2; errors=$((errors + 1)); }
warn() { echo "::warning::$*"; }

# Variables ${NAME} (obligatoires) et ${NAME:défaut} (facultatives) des yml, hors lignes de commentaire.
placeholders=$(grep -hvE '^[[:space:]]*#' "${ymls[@]}" | grep -oE '\$\{[A-Za-z_][A-Za-z0-9_]*(:[^}]*)?\}' || true)
required=$(printf '%s\n' "$placeholders" | grep -E '^\$\{[A-Za-z_][A-Za-z0-9_]*\}$' | sed -E 's/^\$\{([^}]*)\}$/\1/' | sort -u || true)
optional=$(printf '%s\n' "$placeholders" | grep -E ':' | sed -E 's/^\$\{([A-Za-z0-9_]+):.*$/\1/' | sort -u || true)

# Noms fournis par compose.prod.yaml : clés « environment: » (indentation de 6 espaces) et interpolations ${...}.
compose_keys=$(grep -E '^[[:space:]]{6}[A-Z][A-Z0-9_]*:' "$compose" | sed -E 's/^[[:space:]]+([A-Z0-9_]+):.*/\1/' | sort -u || true)
compose_interp=$(grep -oE '\$\{[A-Za-z_][A-Za-z0-9_]*' "$compose" | sed 's/^\${//' | sort -u || true)

# Exemple : variables actives (« VAR=valeur ») et commentées (« # VAR=valeur »).
active_lines=$(grep -E '^[A-Z][A-Z0-9_]*=' "$example" || true)
active=$(printf '%s\n' "$active_lines" | sed -E 's/=.*$//' | grep -v '^$' || true)
commented=$(grep -E '^#[[:space:]]*[A-Z][A-Z0-9_]*=' "$example" | sed -E 's/^#[[:space:]]*([A-Z0-9_]+)=.*/\1/' | sort -u || true)

contains() { grep -qxF -- "$2" <<<"$1"; }

# 1. Variables obligatoires.
for v in $required; do
	if contains "$active" "$v" || contains "$compose_keys" "$v"; then continue; fi
	err "\${$v} est obligatoire (sans valeur par défaut) dans application*.yml mais absente de $(basename "$example") et de compose.prod.yaml"
done

# 2. Doublons.
dups=$(printf '%s\n' "$active" | sort | uniq -d || true)
for v in $dups; do err "$v est défini plusieurs fois dans $(basename "$example")"; done

# 3. Aucun secret réel : valeur vide ou marqueur CHANGE_ME.
while IFS= read -r line; do
	[[ -n $line ]] || continue
	name=${line%%=*}
	value=${line#*=}
	if [[ $name =~ (PASSWORD|KEY|SALT|SECRET|TOKEN) ]] && [[ -n $value && $value != CHANGE_ME* ]]; then
		err "$name a une valeur dans $(basename "$example") : seuls vide ou CHANGE_ME sont admis pour un secret"
	fi
done <<<"$active_lines"

# Avertissements : variables inconnues et facultatives non documentées.
known=$(printf '%s\n%s\n%s\n%s\n%s\n' "$required" "$optional" "$compose_keys" "$compose_interp" \
	"SPRING_SECURITY_USER_NAME
SPRING_SECURITY_USER_PASSWORD
EVALIO_ALERT_WEBHOOK_URL" | grep -v '^$' | sort -u)
for v in $(printf '%s\n%s\n' "$active" "$commented" | sort -u); do
	# Surcharges par liaison relâchée (evalio.rate-limit.limits.*, evalio.request-limits.*) : pas de ${...} dans les yml.
	[[ $v =~ ^EVALIO_(RATE_LIMIT|REQUEST_LIMITS)_ ]] && continue
	# Variables lues par les scripts d'exploitation (deploy/backup/*.sh), pas par le backend ni compose.
	[[ $v =~ ^EVALIO_(BACKUP|ALERT)_ ]] && continue
	contains "$known" "$v" || warn "$v est dans $(basename "$example") mais n'est lue ni par application*.yml ni par compose.prod.yaml (faute de frappe, ou variable d'une branche non fusionnée)"
done
for v in $optional; do
	if contains "$active" "$v" || contains "$commented" "$v"; then continue; fi
	warn "\${$v:…} (facultative) n'est pas mentionnée dans $(basename "$example")"
done

if [[ $errors -gt 0 ]]; then
	echo "$errors erreur(s)." >&2
	exit 1
fi
echo "OK : $(basename "$example") couvre les variables obligatoires de $(printf '%s ' "${ymls[@]##*/}")"
