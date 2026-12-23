# keycloak-init/

Parent: `../AGENTS.md`. Fresh `mosip` realm via admin REST. `FROM python:3.7`. Not for 16 JSON/dump import.

```text
keycloak-init/
├── Dockerfile           # COPY keycloak_init.py; ENTRYPOINT unquoted $KEYCLOAK_*
├── keycloak_init.py     # 4 positionals: URL USER PASSWORD yaml
├── keycloak_logout.py   # not in image
├── requirements.txt     # python-keycloak==0.26.1 PyYAML==5.4.1
├── input.yaml           # placeholders only
├── users.yaml
├── run.sh               # sample; do not run as committed
└── README.md
```

`main` per realm: del realms → create (user-profile + `session_state` on 17+) → roles/clients/scopes/flows → clients (`redirectUris=['*']`, `basic`) → users. Secret env: `<name_underscores>_secret` else random 16. YAML source of truth for cluster: `../helm/keycloak-init/values.yaml`.
