# Local development setup for Keycloak

Run Keycloak 26.8.3 on a development machine with the MOSIP provider jar and theme, then provision the `mosip` realm. Docker Compose starts Postgres and Keycloak. Maven builds `keycloak-providers` on the host. The same launcher pattern as pre-registration: `up`, then `run`, then a smoke check.

Test checklist, captcha, Path B, MOSIP modules, and `master-realm.json`: [README.md](README.md). 16.1.1 data: [migration.md](migration.md).

## Choose a setup path

| Setup path | Suitable for | Instructions |
|---|---|---|
| Fresh `mosip` realm | Empty laptop IAM (`input.yaml`) | [Quick start](#quick-start) then `init` |
| 16 data (Path A) | Keep 727 users / 45 clients | [migration.md](migration.md) then `run-local.bat migrate` |
| Test all / out of this loop | Browser checks, dump, captcha, IDA/PMS/prereg, master JSON | [README.md](README.md) |

## System requirements and prerequisites

| Requirement | Check |
|---|---|
| JDK 21 | `java -version` |
| Maven 3.9 or later | `mvn -v` should also show JDK 21 |
| Docker Compose v2 | `docker compose version` |

Pre-registration's mock-smtp already uses host port 8080, so this stack publishes Keycloak on host port 8180. Inside the Compose network the container port is still 8080.

## What runs where

| Process | Where | Port |
|---|---|---|
| Postgres database `keycloak` | Docker | 5456 |
| Keycloak 26.8.3 (`quay.io/keycloak/keycloak:26.8.3`) | Docker | host 8180 → container 8080, context `/auth` |
| `mosip-keycloak-providers.jar` and the `mosip` theme | Mounted into the Keycloak container |  |
| Realm init (`keycloak_init.py`) | One-shot `python:3.11` container |  |

Keycloak is started with `start` and not `--optimized`, so the mounted jar, theme, database, and `/auth` path are applied at boot. Local admin user is `admin` / `admin`. Postgres user is `postgres` / `mosip123`. Captcha site and secret values used by `init` are placeholders (`local-site-key`, `local-secret`); Google will reject them. They exist so the `recaptcha-u-p-form` execution can be created.

## Quick start

From `local-dev-setup`.

### 1. Start Postgres

**Windows Command Prompt**

```bat
run-local.bat up
```

**macOS / Linux / Git Bash**

```sh
bash run-local.sh up
```

### 2. Build the provider jar and start Keycloak

**Windows Command Prompt**

```bat
run-local.bat run
```

**macOS / Linux / Git Bash**

```sh
bash run-local.sh run
```

`run` is Maven package plus starting Keycloak. The first boot builds the Quarkus server inside the container and can take a few minutes. `up` does not start Keycloak.

### 3. Provision the mosip realm

**Windows Command Prompt**

```bat
run-local.bat init
```

**macOS / Linux / Git Bash**

```sh
bash run-local.sh init
```

### 4. Verify

**Windows Command Prompt**

```bat
run-local.bat smoke
run-local.bat test
```

**macOS / Linux / Git Bash**

```sh
bash run-local.sh smoke
bash run-local.sh test
```

Expect HTTP 200 from http://127.0.0.1:8180/auth/realms/master. `test` runs [apitest.py](apitest.py) (themes, discovery, token, providers). After a 16 JSON import, extra migrate assertions run automatically.

| Page | URL |
|---|---|
| Admin console | http://localhost:8180/auth/admin/ |
| MOSIP realm (after init) | http://localhost:8180/auth/admin/mosip/console/ |

Sign in as `admin` / `admin`.

To load a 16.1.1 `mosip` realm (727 users) instead of `init`, follow [migration.md](migration.md) and run `run-local.bat migrate`. Do not run `init` and `migrate` on the same volume. Full checks: [README.md — Test all](README.md#test-all-laptop).

## Make a change and run checks

After changing Java under `keycloak-providers`, stop Keycloak, then `run` again so the new jar is packaged and the container restarts. A theme-only change is picked up on `start` because the theme directory is mounted.

| Check | Windows Command Prompt | macOS / Linux Bash |
|---|---|---|
| Rebuild and start | `run-local.bat stop`, then `run-local.bat run` | `bash run-local.sh stop`, then `bash run-local.sh run` |
| Start the existing jar | `run-local.bat start` | `bash run-local.sh start` |
| Readiness | `run-local.bat smoke` | `bash run-local.sh smoke` |
| API checks | `run-local.bat test` | `bash run-local.sh test` |

## Daily use and stopping services

| Task | Windows Command Prompt | macOS / Linux Bash |
|---|---|---|
| Postgres only | `run-local.bat up` | `bash run-local.sh up` |
| Stop, keep data | `run-local.bat stop` | `bash run-local.sh stop` |
| Status | `run-local.bat status` | `bash run-local.sh status` |
| Logs | `run-local.bat logs` | `bash run-local.sh logs` |

## Data management and reset

`wipe` runs `docker compose down -v`. That deletes the local Keycloak database. Back up anything you need first. Run `run` and `init` again afterwards.

**Windows Command Prompt**

```bat
run-local.bat wipe
```

**macOS / Linux / Git Bash**

```sh
bash run-local.sh wipe
```

## Troubleshooting

| Symptom | Fix |
|---|---|
| Port 8180 already in use | See which process owns it, then change the host port in `deps/docker-compose.yml`. |
| `Missing ... mosip-keycloak-providers.jar` | `run` or `rebuild` before `start`. Docker must not be allowed to create a directory at that mount path. |
| Keycloak stays down for several minutes | First `start` runs `kc.sh build` inside the container. Follow `logs`. |
| `init` cannot find the network | `start` Keycloak first so the `keycloak-local` Compose network exists. |
| Realm `mosip` is missing | `smoke` only checks the master realm. Run `init`. |
| Captcha checkbox fails in the browser | Expected. Local keys are placeholders, not a Google site key. |
| Want dump / Liquibase / live captcha / IDA | Not this Compose stack. [README.md — Not in this laptop loop](README.md#not-in-this-laptop-loop). |

## Not in this laptop loop

`run-local` does not cover these. Details: [README.md](README.md#not-in-this-laptop-loop) and [migration.md Path B](migration.md#path-b--postgres-dump-cluster).

| Item | Why it is out |
|---|---|
| Path B (16 dump + Liquibase) | Must restore into a **new** DB **before** first 26 start. Dump replaces `master`; `admin` / `admin` is gone. |
| Live Google captcha | `init` uses `local-site-key` / `local-secret`. Imported 16 `browser` flow has no login captcha. |
| IDA, PMS, pre-registration | This folder starts only Postgres + Keycloak. Those services still call the previous IAM host. |
| Import `master-realm.json` | Replaces 26 `master`. Path A keeps bootstrap admin. Path B uses the dump, not that file. |

## License

[Mozilla Public License 2.0](../LICENSE)
