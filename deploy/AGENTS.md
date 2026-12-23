# deploy/

Parent: `../AGENTS.md`. Charts elsewhere: `mosip/keycloak` **7.1.18**, `mosip/keycloak-init` `0.0.1-develop`. Read `README.md` first.

```text
deploy/
├── README.md
├── install.sh                 # ns keycloak; 26 image; blocks iam.sandbox.xyz.net
├── values.yaml                # runAsUser 1000; no KEYCLOAK_EXTRA_ARGS
├── istio-addons-values.yaml   # placeholder host
├── keycloak_init.sh           # fresh realm Job
├── import-init.sh
├── import-init-values.yaml
├── upgrade-init.sh
├── upgrade-init-values.yaml
├── update_secret.sh
├── delete.sh
├── copy_cm.sh
├── copy_secrets.sh
└── keycloak-db-init-job.yaml  # mosipid/postgresql:14.2.0-debian-10-r70
```

`istio-injection=disabled` ok. Image `mosipqa/mosip-keycloak-26:develop`. `clientSecrets.secret` stay `""`. Placeholders only.
