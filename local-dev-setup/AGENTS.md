# local-dev-setup/

Parent: `../AGENTS.md`. How-to: `README.md`. 16 data: `migration.md`. Do not use `../deploy/install.sh`.

```text
local-dev-setup/
├── README.md
├── local-dev-setup.md
├── migration.md
├── migrate.py
├── apitest.py
├── input.yaml
├── run-local.bat | run-local.sh     # up run start init migrate smoke test wipe
├── deps/docker-compose.yml          # postgres:16 :5456; KC 26.8.3 :8180→8080/auth
└── .local/                          # gitignored dumps/JSON
```

`:5456` postgres/`mosip123`. `:8180/auth` admin/admin. Init: `http://keycloak:8080/auth/`. Edit `deps/`, `input.yaml`, `apitest.py`, `../keycloak-providers`.
