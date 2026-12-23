# local-dev-setup

Postgres in Compose. Keycloak 26.8.3 in Compose with the host-built provider jar. How-to: README.md and local-dev-setup.md. 16 → 26 data: migration.md.

```text
5456 postgres keycloak / mosip123
8180 keycloak host → container 8080/auth   admin / admin
```

`run-local.bat|sh up` then `run` then `init` then `smoke` then `test`. 16 data lives in `.local/` (gitignored) — see `migration.md` and `migrate`. API checks: `apitest.py` (`test`).

- Edit `deps/docker-compose.yml`, `input.yaml`, `apitest.py`, and `../keycloak-providers` only for this loop.
- Do not point `../deploy/install.sh` at this stack.
- Host `:8180` so pre-registration mock-smtp can keep `:8080`.
- `:8180` down → `run` / `start` has not finished. Realm missing → `init` has not been run.
