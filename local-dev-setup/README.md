# local-dev-setup

Laptop Keycloak **26.8.3** with the MOSIP provider jar and theme. Docker Compose runs Postgres and Keycloak. Maven builds `keycloak-providers` on the host. Same launcher pattern as pre-registration: `up`, `run`, then a check.

| Doc | Contents |
|---|---|
| [local-dev-setup.md](local-dev-setup.md) | Prerequisites, ports, daily commands, troubleshooting |
| [migration.md](migration.md) | 16.1.1 **data** (Path A JSON, Path B dump) |
| [../keycloak-quarkus/migration.md](../keycloak-quarkus/migration.md) | 16.1.1 **image** → 26.8.3 (env, theme, SPI) |
| `.local/` | Gitignored backups (not pushed) |

There are **no JUnit tests** in this repository. CI lints `helm/keycloak-init/**` only. Laptop IAM checks: `run-local.bat test` ([apitest.py](apitest.py)). That is not [mosip-functional-tests](https://github.com/mosip/mosip-functional-tests) (cluster apitest-rig for IDA/PMS/prereg).

## Ports and users

| Process | Port | Credentials |
|---|---|---|
| Postgres `keycloak` | 5456 | `postgres` / `mosip123` |
| Keycloak 26.8.3 | host 8180 → container 8080, path `/auth` | `admin` / `admin` (Path A / `init` only) |

Host `:8180` leaves pre-registration mock-smtp on `:8080`. Do not point `../deploy/install.sh` at this stack.

## Choose one database

`init` and `migrate` both create realm `mosip`. **Do not run both** on the same volume. `migrate` starts with `wipe`.

| Path | Command | Data | Master login |
|---|---|---|---|
| Fresh realm | `run-local.bat run` then `init` then `smoke` | `input.yaml` (empty MOSIP clients/roles) | `admin` / `admin` |
| 16 data (Path A) | `run-local.bat migrate` | `.local/export/mosip-realm.json` (727 users, 45 clients) | `admin` / `admin` |

Path B (Postgres dump + Liquibase) is **not** a `run-local` command. See [Not in this laptop loop](#not-in-this-laptop-loop).

From `local-dev-setup` in **Windows Command Prompt** (`bash run-local.sh …` on macOS/Linux).

## Test all (laptop)

### A. 16 data already in `.local/` (keep the 727 users)

Do **not** run `wipe` or `migrate` again unless you want an empty database.

```bat
run-local.bat start
run-local.bat smoke
run-local.bat test
```

`test` is [apitest.py](apitest.py): discovery `/auth`, themes `mosip`, admin/account HTML, login page, JWKS, `client_credentials` (no secrets printed). After migrate it also checks **clients ≥ 45**, enabled users **≥ 700**, `session_state` scope, `registration-profile-action`, and user `kc16-local-smoke`.

Or: `python apitest.py http://127.0.0.1:8180/auth/ admin admin`

Rebuild the jar after Java changes:

```bat
run-local.bat stop
run-local.bat run
run-local.bat migrate-repair
```

If `.local/export/mosip-realm.json` is missing, decrypt the bundle first ([migration.md](migration.md)).

### B. Fresh empty realm

This **deletes** imported 16 data.

```bat
run-local.bat wipe
run-local.bat run
run-local.bat init
run-local.bat smoke
run-local.bat test
```

### Browser (use `localhost`, not `127.0.0.1`)

Realm `frontendUrl` after repair is `http://localhost:8180/auth`. Keycloak rejects `127.0.0.1` as `Invalid parameter: redirect_uri`.

| What | URL | Sign in | Pass |
|---|---|---|---|
| Master admin | http://localhost:8180/auth/admin/ | `admin` / `admin` | Console loads |
| MOSIP admin | http://localhost:8180/auth/admin/mosip/console/ | same admin, switch realm to `mosip` | No `index.ftl` 500; MOSIP logo / pink CSS |
| Login theme | http://localhost:8180/auth/realms/mosip/account/ | — | MOSIP logo, pink heading |
| Account | same URL | Path A: `kc16-local-smoke` / `mosip1234` | Account console loads (parent `keycloak.v3`) |
| Auth code | [16-style account login](http://localhost:8180/auth/realms/mosip/protocol/openid-connect/auth?client_id=account&redirect_uri=http%3A%2F%2Flocalhost%3A8180%2Fauth%2Frealms%2Fmosip%2Faccount%2F&response_type=code&scope=openid) | `kc16-local-smoke` / `mosip1234` | Redirect contains `code=` |
| Discovery | http://localhost:8180/auth/realms/mosip/.well-known/openid-configuration | — | `issuer` contains `/auth/realms/mosip` |

Imported 16 password hashes stay as hashes; you do not have those plaintext passwords. Do not try imported usernames unless you reset one in admin.

After login, the redirect may also contain `session_state=` (repair adds mapper `oidc-session-state-mapper`).

### Packaging (Keycloak does not need to be running)

```bat
cd ..\helm\keycloak-init
helm dependency update
helm lint .
```

```bat
cd d:\Project\Mosip\Keycloak
docker build -f keycloak-quarkus\Dockerfile -t mosip-keycloak-26:local .
docker build -t keycloak-init:local .\keycloak-init
```

Laptop Compose still uses stock `quay.io/keycloak/keycloak:26.8.3` plus mounted jar and theme. The Docker builds are what `deploy/install.sh` ships.

## Not in this laptop loop

`run-local` does not start MOSIP modules, does not restore the 16 dump, does not use live Google keys, and does not import `master`.

### Path B — 16 Postgres dump + Liquibase

File: the `*.dump` in `.local/` (`pg_dump -Fc` of 16.1.1 `bitnami_keycloak`).

**Why it is not `run-local.bat`:** Compose starts Keycloak on an empty database and writes a 26 schema. Restoring a 16 dump onto that volume is invalid. Path B must restore into a **new** database **before** the first 26 start. The dump includes **master**; laptop `admin` / `admin` is ignored, so `migrate-repair` cannot authenticate.

**Where to run it:** cluster cutover (or a dedicated Postgres that Keycloak 26 has never opened). Procedure: [migration.md Path B](migration.md#path-b--postgres-dump-cluster).

**Do not:** restore onto the live 16 volume; run 16 and 26 against the same DB; use stock Keycloak without `mosip-keycloak-providers.jar` and `theme/mosip`.

### Live Google captcha

`init` injects placeholders:

```text
ctk-captcha-site-key=local-site-key
ctk-captcha-secret-key=local-secret
ctk-captcha-use-recaptcha-net=false
```

Google will fail the widget. That is expected. The execution `recaptcha-u-p-form` is still created on the **init** flow `Browser With Recaptcha`.

Path A: default `browser` flow is username/password. There is **no** login captcha box. Registration may still run Keycloak `registration-recaptcha-action` with keys from the 16 JSON, which will not match `localhost`.

To use real keys later (cluster, not this Compose file): set env `<authenticator-alias>-site-key` and `<authenticator-alias>-secret-key` on the init Job, register the IAM hostname in the Google reCAPTCHA admin, and keep secrets out of git. Login provider id stays `recaptcha-u-p-form`; config keys stay `site.key`, `secret`, `useRecaptchaNet`.

### IDA, PMS, pre-registration against existing IAM hostnames

This folder starts **only** Postgres + Keycloak. IDA, PMS, pre-registration, and other MOSIP services stay on whatever IAM URL they already have.

After Path A repair, realm `frontendUrl` is `http://localhost:8180/auth`. Clients still have previous redirect URIs and secrets from the JSON. A MOSIP pod that calls the old IAM host will not hit this laptop.

On cutover: install 26 with `deploy/install.sh`, import or restore onto that cluster, set `frontendUrl` to `https://<iam-host>/auth`, point each module’s Keycloak URL at that host, then `client_credentials` for one confidential client. DNS last. Rollback is DNS to 16.

### Importing `master-realm.json`

`.local/export/master-realm.json` is the 16 `master` export (1 user, 7 clients). **Do not** POST it to Keycloak 26.

| If you import it | What happens |
|---|---|
| Path A / `init` laptop | 26 bootstrap `admin` / `admin` is replaced or merged with 16 master. Local scripts expect `admin` / `admin`. |
| Themes | 16 master has no MOSIP 26 admin theme. |
| Path B | Master arrives via the **dump**, not this file. Sign in with the 16 master user. |

Keep the file next to `mosip-realm.json` as a reference. `run-local.bat migrate` never reads it.

## Theme

All four realm theme names stay `mosip`. Login is the MOSIP FTL. Admin parents `keycloak.v2`; account parents `keycloak.v3`. The 16 AngularJS admin (`index.ftl`) and PatternFly v1 account console cannot boot on 26.

## License

[Mozilla Public License 2.0](../LICENSE)
