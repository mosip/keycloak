# helm/keycloak-init/

Parent: `../../AGENTS.md`. One-shot Job. CI: `verify-keycloak-init.yml`.

```text
helm/keycloak-init/
├── Chart.yaml           # 0.0.1-develop
├── values.yaml          # realm SoT; secret: ""
├── README.md
└── templates/
    ├── job.yaml
    ├── configmap.yaml
    ├── client-secrets.yaml
    ├── serviceaccount.yaml
    ├── _helpers.tpl
    └── tests/test-connection.yaml
```

Image `mosipqa/keycloak-init:develop`. Needs CM `keycloak-host` / `keycloak-env-vars`, Secret `keycloak`. No Service. Hosts `--set` from `../../deploy/*.sh`.

```bash
helm dependency update && helm lint .
```
