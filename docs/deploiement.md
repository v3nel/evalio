# Déploiement

La procédure complète (serveur, domaine HTTPS, secrets, URL CAS, déploiement, rollback, smoke test et validations avant
la mise en ligne) est dans **[`docs/exploitation/deploiement.md`](exploitation/deploiement.md)**.

En deux lignes, une fois le serveur préparé : `sudo -iu evalio evalio-deploy vX.Y.Z` déploie un tag, et
`.github/workflows/deploy-prod.yml` fait la même chose en SSH sur un tag `v*` (inerte tant qu'il n'est pas configuré).

Fichiers concernés : [`compose.prod.yaml`](../compose.prod.yaml), [`deploy/Caddyfile`](../deploy/Caddyfile),
[`deploy/.env.prod.example`](../deploy/.env.prod.example), [`deploy/server/bootstrap.sh`](../deploy/server/bootstrap.sh),
[`deploy/server/deploy.sh`](../deploy/server/deploy.sh).
