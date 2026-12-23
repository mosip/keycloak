# deploy/

Parent: `../AGENTS.md`. Values and scripts for charts published elsewhere: `mosip/keycloak` **7.1.18**, `mosip/keycloak-init` `0.0.1-develop`, `mosip/istio-addons` `1.0.0`. Read `README.md` before running a script.

```text
deploy/
├── README.md                     # Keycloak 26 export/import; PVC needs a Retain class or data dies with the chart
├── install.sh                    # ns keycloak; blocks on host iam.sandbox.xyz.net; pins chart 7.1.18
├── values.yaml                   # chart 7.1.18 overrides for the 26 image; runAsUser 1000
├── istio-addons-values.yaml      # placeholder host; ingressgateway-internal
├── import-init.sh                # keycloak-init chart after an existing import
├── import-init-values.yaml       # del_realms: [preregistration]; keep twin of the upgrade file
├── upgrade-init.sh               # upgrade Job, wait 600s, uninstall, then import pass
├── upgrade-init-values.yaml
├── keycloak_init.sh              # interactive first init; prompts SMTP
├── update_secret.sh              # rewrite Secret keycloak key admin-password (header comment says plural)
├── delete.sh                     # interactive helm delete of keycloak, keycloak-init, istio-addons
├── copy_cm.sh                    # postgres-setup-config: ns postgres → keycloak
├── copy_secrets.sh               # Secret postgres-postgresql: ns postgres → keycloak (superuser only)
└── keycloak-db-init-job.yaml     # external-DB user Job; image mosipid/postgresql:14.2.0-debian-10-r70
```

`install.sh` sets `istio-injection=disabled` on purpose (TODO in the script). Image override `mosipqa/mosip-keycloak-26:develop` (Keycloak 26.8.3). Postgres `mosipid/postgresql:14.2.0-debian-10-r70`.

`values.yaml`: `service.type: ClusterIP`, `auth.adminUser: admin`, ingress off, `proxyAddressForwarding`, runAsUser `1000`. `token-exchange` and `admin-fine-grained-authz` are baked into the 26 image. JGroups pod `get`/`list` remains.

`clientSecrets`: leave `secret: ""`. Ignore comments that say to paste a real secret. Pin with `extraEnvVarsSecret` (`../helm/keycloak-init/AGENTS.md`). Hosts and passwords stay placeholders.

Chart pin stays `7.1.18`. Edit `istio-addons-values.yaml` before `install.sh`; do not pipe answers at the host prompt.
