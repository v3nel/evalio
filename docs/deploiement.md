# Déploiement

La procédure complète (serveur, domaine HTTPS, secrets, URL CAS, déploiement, rollback, smoke test et validations avant
la mise en ligne) est dans **[`docs/exploitation/deploiement.md`](exploitation/deploiement.md)**.

En deux lignes, une fois le serveur préparé : `sudo -iu evalio evalio-deploy vX.Y.Z` déploie un tag, et
`.github/workflows/deploy-prod.yml` fait la même chose en SSH sur un tag `v*` (inerte tant qu'il n'est pas configuré).

Fichiers concernés : [`compose.prod.yaml`](../compose.prod.yaml), [`deploy/Caddyfile`](../deploy/Caddyfile),
[`deploy/.env.prod.example`](../deploy/.env.prod.example), [`deploy/server/bootstrap.sh`](../deploy/server/bootstrap.sh),
[`deploy/server/deploy.sh`](../deploy/server/deploy.sh).

## Procédures d'exploitation

| Sujet | Document |
| --- | --- |
| Déploiement, smoke test, **rollback** (§ 8.3), checklist de mise en ligne | [`exploitation/deploiement.md`](exploitation/deploiement.md) |
| Sauvegardes chiffrées, copie hors serveur, rétention 30 jours, restauration | [`exploitation/sauvegarde.md`](exploitation/sauvegarde.md) |
| Supervision et alertes (sondes, `check-host.sh`, tests d'alerte) | [`exploitation/supervision.md`](exploitation/supervision.md) |
| **Réponse à incident** : détection, qualification, confinement, communication, post-mortem | [`exploitation/incident.md`](exploitation/incident.md) |
| **Rotation des secrets** (base, CAS, sel ConfigCat, clé age, SSH de déploiement…) | [`exploitation/rotation-secrets.md`](exploitation/rotation-secrets.md) |
| **Fuite de données** : DPO, CNIL sous 72 h, registre, information des personnes | [`exploitation/fuite-de-donnees.md`](exploitation/fuite-de-donnees.md) |
| Revue de sécurité (rate limiting, en-têtes, secrets) | [`securite/revue-securite.md`](securite/revue-securite.md) |
| Politique de rétention RGPD (purge du 20 août) | [`rgpd/politique-retention.md`](rgpd/politique-retention.md) |

La **checklist de mise en production V1** (preuves, statut de chaque case, ce qui reste à faire à la main) est dans
[`exploitation/checklist-mise-en-prod.md`](exploitation/checklist-mise-en-prod.md).
