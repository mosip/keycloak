# Migrate Keycloak 16.1.1 data onto local Keycloak 26

Use this when you must keep existing 16 users, clients, roles, and secrets. A fresh `init` does **not** copy that data.

Image, env, theme, and provider changes (what everyone following 26 should read first): [../keycloak-quarkus/migration.md](../keycloak-quarkus/migration.md). Repo map: [../README.md](../README.md).

This is a **new local database**. It does not touch a live 16 volume. Keep dumps and realm JSON under `local-dev-setup/.local/` (gitignored).

## What you need

| Item | Notes |
|---|---|
| Encrypted bundle | The 16 backup `.enc` file, placed in `.local/` |
| Password | The AES password for that file (not a Keycloak user password) |
| OpenSSL | Git for Windows includes `C:\Program Files\Git\usr\bin\openssl.exe` |
| Docker, JDK 21, Maven | Same as [local-dev-setup.md](local-dev-setup.md) |
| Provider jar | Built by `run-local.bat rebuild` / `run` |

Expected 16 counts from the sample inventory: **mosip 727 users, 45 clients, 170 roles**. Master is **not** imported.

## Which path to use

| Path | Use when | Local launcher |
|---|---|---|
| **A. Realm JSON import** (default here) | Laptop test. Keeps local master `admin` / `admin`. Imports only `mosip`. | `run-local.bat migrate` |
| **B. Postgres dump + 26 first start** | Cluster cutover. Liquibase upgrades 16→26 in place. Master admin is the **16** master user, not `admin`/`admin`. | Not the default local command. Steps in [Path B](#path-b-postgres-dump-cluster). |

Do **not** restore the 16 dump onto the live 16 volume. Do **not** import `master-realm.json` into 26.

`spi-keycloak.jar` and `keycloak-metrics-spi-2.5.3.jar` from the bundle stay unused. Local Keycloak already mounts `mosip-keycloak-providers.jar` (`registration-profile-action`, `recaptcha-u-p-form`, `oidc-session-state-mapper`) and `keycloak-quarkus/theme/mosip`.

---

## Path A — local JSON import (test this first)

### 1. Put the bundle in `.local/` and decrypt

From `local-dev-setup`. Copy the `.enc` file into `.local/` if it is not already there.

**Windows Command Prompt**

```bat
mkdir .local
copy path\to\16-backup.tar.gz.enc .local\backup.tar.gz.enc
"C:\Program Files\Git\usr\bin\openssl.exe" enc -d -aes-256-cbc -pbkdf2 -iter 600000 -in .local\backup.tar.gz.enc -out .local\backup.tar.gz
tar -xzf .local\backup.tar.gz -C .local
```

OpenSSL will prompt for the AES password.

**macOS / Linux / Git Bash:**

```sh
mkdir -p .local
cp 16-backup.tar.gz.enc .local/backup.tar.gz.enc
openssl enc -d -aes-256-cbc -pbkdf2 -iter 600000 \
  -in .local/backup.tar.gz.enc \
  -out .local/backup.tar.gz
tar -xzf .local/backup.tar.gz -C .local
```

You should have:

```text
.local/export/mosip-realm.json      ← used by migrate
.local/export/master-realm.json     ← do not import
.local/*.dump                       ← path B only
.local/README.txt
.local/RESULTS.md
```

SHA-256 of the `.enc` file must be:

`1c9842250c22c8b7bc1ad77039821ff001313179aaaf0b0ba2315a0fb465ba40`

Git ignores `local-dev-setup/.local/`. Do not put the AES password in this folder.

### 2. Run the migration

From `local-dev-setup`. This **wipes** the local Compose volume (empty 26 database), starts Keycloak, imports `mosip`, then applies 26 repairs.

**Windows Command Prompt**

```bat
run-local.bat migrate
```

**macOS / Linux / Git Bash**

```sh
bash run-local.sh migrate
```

That runs, in order:

1. `rebuild` if `keycloak-providers/target/mosip-keycloak-providers.jar` is missing  
2. `wipe` — deletes the local Postgres volume  
3. `start` — Postgres `:5456`, Keycloak `:8180/auth`, admin `admin` / `admin`  
4. `migrate.py import` — POST `mosip-realm.json` (if the single POST fails, realm first, then users in batches)  
5. `migrate.py repair`  
6. `migrate.py verify`

If `.local/export/mosip-realm.json` is missing, the command exits and prints this file.

To import again without wiping Keycloak itself:

```bat
run-local.bat migrate-import
run-local.bat migrate-repair
run-local.bat migrate-verify
```

### 3. What repair changes (and why)

The 16 JSON is a 16.1.1 realm. Keycloak 26 needs extra work. `migrate.py repair` does all of this:

| Step | Why |
|---|---|
| `frontendUrl` = `http://localhost:8180/auth` | The 16 JSON has `https://<iam-host>/auth`. Local redirects must hit 8180. |
| Keep `loginTheme` / `accountTheme` / `adminTheme` / `emailTheme` = `mosip` | Login is still the 16 MOSIP FTL. Admin and account keep the **name** `mosip` but parent `keycloak.v2` / `keycloak.v3` (the 16 AngularJS / PatternFly v1 consoles cannot boot on 26). Local Compose mounts `keycloak-quarkus/theme/mosip`. |
| Strip client `authorizationSettings` | 35 imported clients used JS UMA policies (`type=js`). 26 has no JS policy provider (`upload_scripts` is gone). Clients, secrets, and service accounts still import. |
| Declare partner user-profile attributes + `unmanagedAttributePolicy=ENABLED` | 26 rejects unknown attributes unless they are declared. |
| Client scope `session_state` + mapper `oidc-session-state-mapper` | 16 put `session_state` on tokens; 26 does not. |
| Assign `basic` to every client | 26 puts `sub` on the `basic` scope. |
| Re-add `registration-profile-action` on **registration form** if missing | 24.x DB upgrades strip this execution. JSON import usually keeps it; repair is idempotent. |
| Create local user `kc16-local-smoke` / `mosip1234` | 16 password hashes stay as imported. You do not have those plaintext passwords, so this user is only for a local browser check. |

`upload_scripts` is gone on 26. The sample 16 realm did not use script mappers (`RESULTS.md`). Metrics SPI is not installed locally; Keycloak 26 has `KC_METRICS_ENABLED` if you need it later.

### 4. Check that the data is there

`migrate` already prints `users=` and `clients=`. You want **clients = 45**. User count: `GET .../users/count?enabled=true` is **728** (727 imported + `kc16-local-smoke`). A count without `enabled=true` can be lower because service-account users are omitted.

**Windows Command Prompt**

```bat
run-local.bat migrate-verify
```

Open:

| Page | URL | Sign in |
|---|---|---|
| Admin (master) | http://localhost:8180/auth/admin/ | `admin` / `admin` |
| MOSIP console | http://localhost:8180/auth/admin/mosip/console/ | same master admin, switch realm to `mosip` |
| Account (mosip) | http://localhost:8180/auth/realms/mosip/account/ | `kc16-local-smoke` / `mosip1234` |
| Same 16 account login shape | http://localhost:8180/auth/realms/mosip/protocol/openid-connect/auth?client_id=account&redirect_uri=http%3A%2F%2Flocalhost%3A8180%2Fauth%2Frealms%2Fmosip%2Faccount%2F&response_type=code&scope=openid | `kc16-local-smoke` / `mosip1234` |

Use **localhost**, not `127.0.0.1`. Realm `frontendUrl` is `http://localhost:8180/auth`; Keycloak rejects the other host as `Invalid parameter: redirect_uri`.

After login, the redirect URL should contain `code=` (and may contain `session_state=`). Discovery must stay under `/auth/`:

http://localhost:8180/auth/realms/mosip/.well-known/openid-configuration

In **Users** you should see the 727 imported usernames. Do not reset those passwords unless you are testing one account. Original PBKDF2 hashes were imported.

Partner self-registration: realm `registrationAllowed=true`. Register still runs `registration-profile-action` (PMS fields) plus Keycloak `registration-recaptcha-action` if that execution imported. Local Google captcha keys are placeholders; registration captcha may fail until you set real keys.

Login captcha (`recaptcha-u-p-form`) is **not** on the imported default `browser` flow. That flow is username/password. Do not expect a captcha box on this account login.

### 5. What “complete” means for this laptop test

| Check | Pass |
|---|---|
| Master admin console | 200, login `admin`/`admin` |
| MOSIP admin console | no `index.ftl` 500 |
| User count | 727 from JSON (+ smoke user) |
| Client count | 45 |
| Discovery issuer contains `/auth/realms/mosip` | yes |
| Account authorization code login | code issued for `kc16-local-smoke` |
| Imported users visible | yes (hashes kept) |
| `registration-profile-action` on registration form | listed in verify output |
| `session_state` scope | created by repair |

Not in this laptop test: Path B dump + Liquibase; live Google captcha; IDA / PMS / pre-registration against existing IAM hostnames; importing `master-realm.json`; 16 user plaintext passwords; DNS cutover. See [Not on the laptop](#not-on-the-laptop) and [local-dev-setup/README.md](README.md#not-in-this-laptop-loop).

---

## Path B — Postgres dump (cluster)

Not `run-local.bat`. Local Compose starts Keycloak on an **empty** database and writes a 26 schema first. Restoring a 16 dump from `.local/` onto that volume is invalid.

`RESULTS.md` in the decrypted bundle already ran this dump against stock `quay.io/keycloak/keycloak:26.8.4`: Liquibase `16 → 18 → … → 26`, 727 users, 45 clients, password hashes unchanged, JWKS kids unchanged, 37/37 service-account tokens still valid. Cluster cutover must use **mosip-keycloak-26** (providers + MOSIP theme), not stock.

### Why the laptop skips it

| | Path A (`run-local.bat migrate`) | Path B (dump) |
|---|---|---|
| Database | Empty 26, then JSON import | Restore 16 dump, then first 26 start |
| `master` | 26 bootstrap `admin` / `admin` | 16 master user (JSON `master-realm.json` is not used) |
| `migrate-repair` | Logs in as `admin` / `admin` | That login does not exist |
| 24.x Liquibase | Not applied (JSON import) | **Removes** `registration-profile-action`; you must put it back |

### Cluster steps

Use a **new** database. Stop every Keycloak 16 pod that used the old volume. Never mix 16 and 26 on the same DB. Never restore onto the live 16 volume.

```sh
createdb keycloak
pg_restore -d keycloak --no-owner --no-privileges 16-keycloak.dump
```

Start **mosip-keycloak-26** (`deploy/install.sh` image `mosipqa/mosip-keycloak-26`, not stock), with `KC_HTTP_RELATIVE_PATH=/auth` and `KC_DB=postgres`. First start migrates the schema. Watch logs for Liquibase `16 → 18 → … → 26`.

Then apply the same repairs as Path A, against the **real IAM host** (not localhost):

- `frontendUrl` = `https://<iam-host>/auth`
- themes stay `mosip` (admin parent `keycloak.v2`, account parent `keycloak.v3`)
- user profile attributes + `unmanagedAttributePolicy=ENABLED`
- client scope `session_state` + mapper `oidc-session-state-mapper`
- assign `basic` on clients
- put `registration-profile-action` back on the registration form

The 26 image must include `keycloak-quarkus/theme/mosip`. The 16 AngularJS admin theme 500s on 26.

Sign in with the 16 **master** user. Bootstrap `admin` / `admin` is ignored when master already has users.

Do not drop `spi-keycloak.jar` or `keycloak-metrics-spi` from the bundle into 26. Use `mosip-keycloak-providers.jar` and `KC_METRICS_ENABLED` if you need metrics.

---

## Not on the laptop

| Item | What to do instead |
|---|---|
| Path B dump + Liquibase | Cluster steps above. Not Compose `:5456` after Keycloak has already started. |
| Live Google captcha | Cluster init Job env `<alias>-site-key` / `<alias>-secret-key` for the IAM hostname. Local placeholders are `local-site-key` / `local-secret`. The imported 16 `browser` flow has no login captcha (`recaptcha-u-p-form` is an **init** flow). |
| IDA, PMS, pre-registration | Those modules are not started here. After 26 is installed, point each service’s IAM URL at `https://<iam-host>/auth`, then `client_credentials` for one confidential client. DNS cutover last. Rollback is DNS to 16. |
| Import `master-realm.json` | Do not. Path A keeps 26 `master`. Path B loads 16 `master` from the **dump** only. |
| 16 user passwords | Hashes only. Laptop browser user is `kc16-local-smoke` / `mosip1234`. |

---

## After a successful local test

1. Keep 16 running.  
2. Install 26 in another namespace/cluster (`deploy/install.sh` + image `mosipqa/mosip-keycloak-26`).  
3. Repeat Path A (JSON) or Path B (dump) against that 26. Set `frontendUrl` to the real IAM host, not localhost.  
4. Point MOSIP services at 26 and re-run a client-credentials token for one confidential client.  
5. DNS cutover. Rollback is DNS back to 16.

## Troubleshooting

| Symptom | Fix |
|---|---|
| `mosip-realm.json not found` | Decrypt into `local-dev-setup/.local/` so `export/mosip-realm.json` is there. |
| `wipe` deleted a realm you wanted | Local only. Live 16 is untouched. Copy the JSON again if you deleted `.local`. |
| Import HTTP 400 | `migrate.py` falls back to realm-then-users. Read the Python traceback. 16-only fields can fail; open an issue with the **status and field name**, not the JSON (secrets). |
| MOSIP console HTTP 500 (`index.ftl`) | 16 AngularJS admin theme is on the image. Use `keycloak-quarkus/theme/mosip/admin` (`parent=keycloak.v2`) and restart Keycloak. |
| `session_state` missing in JWT | Repair did not run, or client has no default `session_state` scope. |
| Account login “invalid username or password” | Use `kc16-local-smoke` / `mosip1234`, not master `admin`, and not an imported username unless you reset that user’s password in admin. |
| Captcha on login | Imported 16 browser flow has none. Ignore. |
| Port 8180 busy | Stop the previous `keycloak_local` container. |
| `Invalid parameter: redirect_uri` | Open `http://localhost:8180/...`, not `http://127.0.0.1:8180/...`. |
| `Couldn't find policy provider with type [js]` | `migrate.py` strips `authorizationSettings`. Re-run `migrate-import` with the current script. |
| `timeout` / `Input redirection is not supported` | Use the current `run-local.bat` (wait uses PowerShell `Start-Sleep`). |
| Master login is not `admin` / `admin` | You imported `master-realm.json` or used Path B. Path A never reads that file. Wipe and `migrate` to get 26 bootstrap admin back. |
