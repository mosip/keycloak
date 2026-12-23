# keycloak-init/

Parent: `../AGENTS.md`. Admin REST init via `python-keycloak`. `FROM python:3.7`. Runnable in Docker or locally.

```text
keycloak-init/
├── Dockerfile            # COPY keycloak_init.py only; ENTRYPOINT unquoted $KEYCLOAK_* positionals
├── keycloak_init.py      # class KeycloakSession; main() order below
├── keycloak_logout.py    # not in the image; appends /auth/ itself
├── requirements.txt      # python-keycloak==0.26.1, PyYAML==5.4.1
├── input.yaml            # local example: realms, roles, scopes, clients, users
├── users.yaml            # users-only example
├── run.sh                # sample docker run; do not execute as committed
└── README.md
```

`main()` per realm: delete realms → create realms (declare user-profile attributes; on 17+ add `session_state` scope) → roles / `del_roles` / `del_clients` → client scopes → auth flows → clients (mappers, sa roles, sa client roles, scopes, `basic` scope, flow overrides) → users. New YAML keys join this order. `redirectUris` stays `['*']` unless a public client sets `redirect_urls`. User profile sets `unmanagedAttributePolicy: ENABLED`.

Client secret env: `<client_name_hyphens_to_underscores>_secret`, else `secrets.token_urlsafe(16)`. Callers: `../deploy/*-values.yaml`, `../helm/keycloak-init/values.yaml`.

On error, `assign_client_roles_to_user` and most methods set the admin client realm back to `master` before re-raise. `create_mapper` restores `realm_name` in `finally`.

`mapper_payload`: omit `protocol_mapper` or set `oidc-usermodel-attribute-mapper` for a user-attribute mapper. `oidc-audience-mapper` needs exactly one of `included_client_audience` or `included_custom_audience`. Anything else raises `ValueError`. `validate_configured_mappers` runs first. A re-run skips HTTP 409.

CLI: `server_url user password input_yaml` and optional `--disable_ssl_verify`. Logout adds `client_name realm` and is manual only (`python3 keycloak_logout.py …`).

```bash
pip3 install -r requirements.txt
python3 keycloak_init.py --help
```
