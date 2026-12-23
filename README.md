# Keycloak

[![Maven Package upon a push](https://github.com/mosip/keycloak/actions/workflows/push-trigger.yml/badge.svg?branch=develop)](https://github.com/mosip/keycloak/actions/workflows/push-trigger.yml)

MOSIP IAM packaging around **Keycloak 26.8.3**. This repository does not build Keycloak itself. It ships a theme, Java 21 providers, a Python init job, and Helm/deploy scripts that run on `quay.io/keycloak/keycloak:26.8.3` with context path `/auth`.

Product docs: [MOSIP Keycloak](https://docs.mosip.io/1.2.0/modules/keycloak).

## Which document to open

| You want | Open |
|---|---|
| This overview (layout, build, local vs cluster) | **This README** |
| **16.1.1 → 26.8.3** image, env, theme, providers | [keycloak-quarkus/migration.md](keycloak-quarkus/migration.md) |
| Cluster `install.sh` (chart 7.1.18) | [deploy/README.md](deploy/README.md) |
| Laptop Compose, `run-local`, API checks | [local-dev-setup/README.md](local-dev-setup/README.md) |
| Laptop **16 data** (JSON import or dump) | [local-dev-setup/migration.md](local-dev-setup/migration.md) |

## Layout

| Path | Role |
|---|---|
| `keycloak-providers/` | Java 21 source for `mosip-keycloak-providers.jar` (Keycloak 26 SPI) |
| `keycloak-quarkus/` | Image `mosip-keycloak-26`: providers jar, MOSIP theme, `KEYCLOAK_*` → `KC_*` |
| `keycloak-init/` | Python admin REST init (`python:3.7` in the image) |
| `helm/keycloak-init/` | Kubernetes Job chart (CI lints this tree) |
| `deploy/` | Cluster install of chart `mosip/keycloak` **7.1.18** + init |
| `local-dev-setup/` | Laptop Compose: Postgres `:5456`, Keycloak `:8180/auth` |
| `realm.json` | Sample realm (cluster/init use `input.yaml` / Helm values) |

There is no `mosipid/mosip-keycloak` image and no `start-dev`. Admin CLI on the 26 image is `/opt/keycloak/bin/kcadm.sh`.

## Build images

From the repository root:

```sh
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
docker build -t REG/keycloak-init:tag ./keycloak-init
```

Develop tags: `mosipqa/mosip-keycloak-26:develop`, `mosipqa/keycloak-init:develop`. Release: `mosipid/…:1.3.0`.

## Cluster install

`deploy/install.sh` installs chart `mosip/keycloak` **7.1.18** with image `mosipqa/mosip-keycloak-26:develop` (Keycloak 26.8.3, `/auth`). Postgres remains `mosipid/postgresql:14.2.0-debian-10-r70`. Then `deploy/keycloak_init.sh` loads the `mosip` realm.

Edit `deploy/istio-addons-values.yaml` before `install.sh` if the host is still the placeholder `iam.sandbox.xyz.net`. Do not point `deploy/install.sh` at the laptop Compose stack. Cluster procedure: [deploy/README.md](deploy/README.md).

## Local development

Laptop loop is [local-dev-setup/README.md](local-dev-setup/README.md). Launcher: `run-local.bat` (Windows) or `bash run-local.sh`.

| | |
|---|---|
| Postgres | `:5456` — user `postgres` / `mosip123`, database `keycloak` |
| Keycloak | host `:8180` → container `:8080/auth` — admin `admin` / `admin` |
| Theme / providers | bind-mounted from this repo (`start`, not `--optimized`) |

Host `:8180` leaves pre-registration mock-smtp on `:8080`.

**Fresh empty `mosip` realm** (not imported 16 users):

```bat
cd local-dev-setup
run-local.bat up
run-local.bat run
run-local.bat init
run-local.bat smoke
```

**16.1.1 realm data** (727 users, 45 clients) — Path A JSON import, not `init`:

```bat
cd local-dev-setup
run-local.bat migrate
```

`migrate` wipes the local volume. Decrypt the backup into `local-dev-setup/.local/` first ([migration.md](local-dev-setup/migration.md)). Do not import `master-realm.json`.

This repository has no JUnit tests. CI lints `helm/keycloak-init/**`. Laptop IAM API checks: `run-local.bat test` (`local-dev-setup/apitest.py`). That is not the cluster apitest-rig in [mosip-functional-tests](https://github.com/mosip/mosip-functional-tests) (IDA/PMS/prereg).

## What the laptop loop does not cover

These are out of `run-local` on purpose. They belong on a **new** cluster/database or on a MOSIP environment, not on Compose `:8180`.

### Path B — 16 Postgres dump + Liquibase

Custom-format `pg_dump` of 16.1.1 `bitnami_keycloak`. First start of Keycloak 26 runs Liquibase `16 → 18 → … → 26`. A prior test of this dump on stock 26 already migrated users/clients/hashes (`local-dev-setup/.local/RESULTS.md` after decrypt).

Laptop Compose is Path A: empty 26 database, then JSON import, master stays `admin` / `admin`. Path B restores **master as well**. Bootstrap `admin` / `admin` is ignored. `migrate-repair` cannot log in as `admin`.

Do this only on a **new** Postgres. Stop every 16 pod first. Never mix 16 and 26 on the same database. Never restore the dump onto the live 16 volume. Use image `mosip-keycloak-26` (providers + theme), not stock Keycloak. Steps: [migration.md Path B](local-dev-setup/migration.md#path-b--postgres-dump-cluster).

### Live Google captcha

Local `init` sets `ctk-captcha-site-key=local-site-key` and `ctk-captcha-secret-key=local-secret` so the `recaptcha-u-p-form` execution exists. Google rejects those values. An imported 16 `browser` flow has **no** login captcha.

Real keys belong in the cluster init Job environment (`<alias>-site-key`, `<alias>-secret-key`, hostname allowed in the Google console). Do not commit them. Login captcha is `recaptcha-u-p-form`. Registration captcha is Keycloak `registration-recaptcha-action` (separate from the login form).

### IDA, PMS, pre-registration against existing IAM hostnames

Imported clients still name the previous IAM host in `frontendUrl` until repair rewrites it to `http://localhost:8180/auth`. MOSIP modules (IDA, PMS, pre-registration, and others) are **not** started here. They keep calling that hostname until you point their IAM URL at the 26 install and re-issue a `client_credentials` token for one confidential client. Cutover is DNS after that. Rollback is DNS back to 16.

### Importing `master-realm.json`

The 16 `master` export is reference only. Importing it onto 26 replaces 26’s own `master` (themes, admin user, clients). Path A and `init` keep Keycloak 26 `master` so laptop login stays `admin` / `admin`. Path B brings 16 `master` **through the dump**, not through that JSON file.

## Theme and providers

Login/email stay the MOSIP FTL (`keycloak-quarkus/theme/mosip`). Admin is a child of `keycloak.v2`; account is a child of `keycloak.v3` (the 16 AngularJS / PatternFly v1 consoles cannot boot on 26). Realm theme **names** remain `mosip`.

Keep `keycloak-providers/` as the live 26 module. Do not drop 16 WildFly jars (`spi-keycloak.jar`, `keycloak-metrics-spi`) into `/opt/keycloak/providers/`.

## Contribution and community

- [Code contributions](https://docs.mosip.io/1.2.0/community/code-contributions)
- [MOSIP Community](https://community.mosip.io/)
- [GitHub issues](https://github.com/mosip/keycloak/issues)

Branch from `develop`. Commits use `git commit -s`.

## License

[Mozilla Public License 2.0](LICENSE)
