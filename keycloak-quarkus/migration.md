# Keycloak 16.1.1 → 26.8.3 (Quarkus)

This folder is the **26 image**. Use this file when you are moving MOSIP IAM off Keycloak **16.1.1** (WildFly / Bitnami / Artemis) onto **26.8.3** (`mosip-keycloak-26`).

| If you need | Open |
|---|---|
| What changed in the image, env, theme, providers | **This file** |
| Repo map, local vs cluster | [../README.md](../README.md) |
| Cluster install (chart still **7.1.18**) | [../deploy/README.md](../deploy/README.md) |
| Laptop Compose and `run-local.bat test` | [../local-dev-setup/README.md](../local-dev-setup/README.md) |
| Step-by-step **data** move (JSON or Postgres dump) | [../local-dev-setup/migration.md](../local-dev-setup/migration.md) |

There is no `mosipid/mosip-keycloak` image. `keycloak-artemis/` and `keycloak-jboss/` are gone. Do not use `start-dev`.

## What you are replacing

| 16.1.1 (old) | 26.8.3 (this folder) |
|---|---|
| WildFly / Bitnami image (`mosipqa/mosip-artemis-keycloak` and similar) | `quay.io/keycloak/keycloak:26.8.3` + this Dockerfile → `mosipqa/mosip-keycloak-26` |
| Chart `mosip/keycloak` **7.1.18** | **Same chart pin.** Image override in `deploy/install.sh` |
| Context `/auth` | Still `/auth` (`KC_HTTP_RELATIVE_PATH=/auth` at image build) |
| Secret `keycloak`, ConfigMap `keycloak-env-vars`, `KEYCLOAK_*` | Same names. Entrypoint maps them onto `KC_*` |
| `KEYCLOAK_EXTRA_ARGS` (`upload_scripts`, `token_exchange`, …) | **Ignored.** Features are `KC_FEATURES=token-exchange,admin-fine-grained-authz`. `upload_scripts` does not exist |
| `kcadm.sh` under Bitnami/WildFly paths | `/opt/keycloak/bin/kcadm.sh` |
| Export via `KEYCLOAK_EXTRA_ARGS` + standalone dir | `/opt/keycloak/bin/kc.sh export` |
| Prebuilt WildFly jars `spi-keycloak.jar`, `recaptcha-login.jar`, `keycloak-metrics-spi` | `mosip-keycloak-providers.jar` (Java 21, `../keycloak-providers`). Metrics: `KC_METRICS_ENABLED` |
| Theme `mosip` AngularJS admin + PatternFly v1 account | Theme **name** still `mosip`. Login/email = MOSIP FTL. Admin parent `keycloak.v2`. Account parent `keycloak.v3` |
| Container uid 1001 (Bitnami chart default) | Official image uid **1000** (`deploy/values.yaml` `runAsUser` / `fsGroup`) |
| JS UMA policies (`type=js`) | No JS policy provider. Strip `authorizationSettings` on import |

## Follow this order

1. **Build or pull** `mosip-keycloak-26` (do not drop 16 jars into a stock 26 container).
2. **Install 26 next to 16** (new namespace/DB). Keep 16 running until DNS cutover.
3. **Move data** — Path A (realm JSON) or Path B (Postgres dump). Details: [local-dev-setup/migration.md](../local-dev-setup/migration.md).
4. **Repair** 26-only gaps (below).
5. Point MOSIP modules at the 26 host. `client_credentials` for one confidential client.
6. DNS to 26. Rollback is DNS back to 16.

Laptop check of Path A: `local-dev-setup` `run-local.bat migrate` then `run-local.bat test`. Do not point `deploy/install.sh` at that Compose stack.

## Image

From the repository root:

```sh
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
```

The image:

- Copies `mosip-keycloak-providers.jar` to `/opt/keycloak/providers/`
- Copies `theme/mosip` to `/opt/keycloak/themes/mosip`
- Runs `kc.sh build` with Postgres, `/auth`, health, `token-exchange`, `admin-fine-grained-authz`
- Starts with `start --optimized` via `entrypoint.sh` (cluster). Laptop Compose uses stock 26.8.3 + bind mounts and `start` (not `--optimized`) so the host jar/theme apply at boot.

## Environment names

Charts and scripts still set **`KEYCLOAK_*`**. The entrypoint copies them when the `KC_*` name is empty:

| Chart / Secret (`KEYCLOAK_*`) | Quarkus (`KC_*`) |
|---|---|
| `KEYCLOAK_ADMIN_USER` | `KC_BOOTSTRAP_ADMIN_USERNAME` |
| `KEYCLOAK_ADMIN_PASSWORD` | `KC_BOOTSTRAP_ADMIN_PASSWORD` |
| `KEYCLOAK_DATABASE_HOST` | `KC_DB_URL_HOST` |
| `KEYCLOAK_DATABASE_PORT` | `KC_DB_URL_PORT` |
| `KEYCLOAK_DATABASE_NAME` | `KC_DB_URL_DATABASE` |
| `KEYCLOAK_DATABASE_USER` | `KC_DB_USERNAME` |
| `KEYCLOAK_DATABASE_PASSWORD` | `KC_DB_PASSWORD` |
| `KEYCLOAK_HTTP_PORT` | `KC_HTTP_PORT` |
| `KEYCLOAK_HOSTNAME` | `KC_HOSTNAME` |
| `KEYCLOAK_PROXY_ADDRESS_FORWARDING=true` | `KC_PROXY_HEADERS=xforwarded` |

Unset hostname → `KC_HOSTNAME_STRICT=false`. HTTP is enabled unless you set otherwise.

**Do not** set `KEYCLOAK_EXTRA_ARGS`. It is not read. Do not enable `upload_scripts`.

## Providers

| 16 jar | 26 provider id | Source |
|---|---|---|
| `spi-keycloak.jar` (PMS registration fields) | `registration-profile-action` | `CustomRegistrationProfile` |
| `recaptcha-login.jar` | `recaptcha-u-p-form` | `RecaptchaUsernamePasswordForm` |
| (16 put `session_state` on tokens itself) | `oidc-session-state-mapper` | `SessionStateMapper` |

Captcha config keys stay `site.key`, `secret`, `useRecaptchaNet`. Init env names stay `<alias>-site-key` / `<alias>-secret-key`.

Do not install `spi-keycloak.jar` or `keycloak-metrics-spi-*.jar` into `/opt/keycloak/providers/` on 26. They are WildFly.

## Theme

Realm settings stay `loginTheme` / `accountTheme` / `adminTheme` / `emailTheme` = **`mosip`**.

| Surface | 16 | 26 (`theme/mosip`) |
|---|---|---|
| Login | MOSIP FTL, logo, RTL, locales, partner fields | Same FTL (parent `keycloak`) |
| Email | `mosip` | parent `keycloak` |
| Admin | AngularJS `index.ftl` | **Child of `keycloak.v2`** + MOSIP CSS/logo. 16 admin 500s (`index.ftl`) |
| Account | PatternFly v1 | **Child of `keycloak.v3`** + MOSIP CSS/logo. 16 account never finishes loading |

Master realm login is stock Keycloak unless you change master’s themes. MOSIP branding is on realm `mosip` (`/auth/admin/mosip/console/`, `/auth/realms/mosip/account/`).

## Data (do not skip)

Two ways to keep users, clients, and secrets. Both need a **new** database. Never mix 16 and 26 on the same Postgres. Never restore onto live 16.

| Path | What it is | Master admin |
|---|---|---|
| **A. Realm JSON** | Import `mosip-realm.json` into empty 26. Default laptop: `run-local.bat migrate` | Stays 26 bootstrap `admin` / `admin` |
| **B. Postgres dump** | `pg_restore` 16 dump, then **first** 26 start (Liquibase `16 → … → 26`) | 16 master user. Bootstrap `admin` is ignored |

**Do not import `master-realm.json`** onto 26 (Path A). Path B loads 16 master from the dump only.

After either path, apply 26 repairs (laptop: `migrate-repair`; cluster: same API steps, `frontendUrl` = `https://<iam-host>/auth`):

- Themes remain `mosip` (this image’s admin/account parents)
- Strip client `authorizationSettings` (JS UMA)
- Declare partner user-profile attributes
- Client scope `session_state` + `oidc-session-state-mapper`
- Assign `basic` (26 `sub` claim)
- Put `registration-profile-action` back if Liquibase 24.x removed it

Commands, counts, and laptop URLs: [../local-dev-setup/migration.md](../local-dev-setup/migration.md).

## Cluster install

Chart pin stays `mosip/keycloak` **7.1.18**. `deploy/install.sh` selects `mosipqa/mosip-keycloak-26:develop`. Edit `deploy/istio-addons-values.yaml` if the host is still the placeholder `iam.sandbox.xyz.net`. `istio-injection=disabled` is intentional.

`deploy/values.yaml`: `runAsUser` / `fsGroup` **1000**, `serviceDiscovery: false`, startup probe for a cold `kc.sh` start.

Then `deploy/keycloak_init.sh` for a **fresh** `mosip` realm. Do not run init with `del_realms` after you have imported 16 data.

## After cutover

1. Discovery issuer still contains `/auth/realms/mosip`.
2. One confidential client `client_credentials` token (JWT has `sub`; user tokens may include `session_state`).
3. Login page is MOSIP (logo, locales). Admin console is not HTTP 500.
4. IDA / PMS / pre-registration: point IAM URL at 26, then DNS. Not started from this folder.

## Out of this image doc

| Item | Where |
|---|---|
| Decrypt 16 backup, `run-local.bat migrate`, browser URLs | [local-dev-setup/migration.md](../local-dev-setup/migration.md) |
| Live Google captcha keys | Cluster init Job env; laptop uses placeholders |
| MOSIP module apitest-rig | [mosip-functional-tests](https://github.com/mosip/mosip-functional-tests) |
| Laptop IAM API checks | `run-local.bat test` (`apitest.py`) |
