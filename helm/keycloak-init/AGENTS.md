# helm/keycloak-init/

Parent: `../../AGENTS.md`. One-shot Job for the keycloak-init image. CI: `.github/workflows/verify-keycloak-init.yml` on any file here.

```text
helm/keycloak-init/
├── Chart.yaml                    # name keycloak-init, 0.0.1-develop, appVersion 1.2.0, bitnami common 1.x
├── values.yaml                   # realm source of truth (not ../../keycloak-init/input.yaml)
├── README.md
└── templates/
    ├── job.yaml                  # batch/v1, restartPolicy Never, backoffLimit 0
    ├── configmap.yaml            # host URLs + <release>-configuration input.yaml from .Values.keycloak.realms
    ├── client-secrets.yaml       # Secret keycloak-client-secrets; empty secret → random 16
    ├── serviceaccount.yaml
    ├── _helpers.tpl
    └── tests/test-connection.yaml   # starter leftover; no Service template exists
```

- Image `mosipqa/keycloak-init:develop`, `pullPolicy: Always`.
- Expects existing objects from the main Keycloak release: ConfigMap `keycloak-host` key `keycloak-internal-service-url`, ConfigMap `keycloak-env-vars` key `KEYCLOAK_ADMIN_USER`, Secret `keycloak` key `admin-password`.
- `keycloak.realms.mosip` is what the Job applies. Keep `clientSecrets[].name` aligned with those clients. Leave `secret: ""`. To pin a value, use an out-of-band Secret named in `extraEnvVarsSecret` (later `envFrom` wins). Never write a real secret into `values.yaml`.
- `keycloakInternalHost` / `keycloakExternalHost` (`iam.sandbox.xyz.net`) are `--set` by `../../deploy/*.sh`.
- `service` and `ingress` values are unused. This chart has no Service.

```bash
helm dependency update && helm lint . && helm install keycloak-init .
```
