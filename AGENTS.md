# AGENTS.md

MOSIP IAM packaging. Does not build Keycloak. Themes, prebuilt jars, and a Python init job on upstream images.

Open only the `AGENTS.md` in the folder you edit.

```text
./
├── keycloak-providers/AGENTS.md   # Java 21 sources for mosip-keycloak-providers.jar
├── keycloak-quarkus/AGENTS.md     # quay.io/keycloak/keycloak:26.8.3, still /auth → mosip-keycloak-26; 16→26: migration.md
├── keycloak-init/AGENTS.md        # python:3.7 admin REST init
├── helm/AGENTS.md                 # parent of the init Job chart
├── helm/keycloak-init/AGENTS.md   # K8s Job; only CI-verified path
├── deploy/AGENTS.md               # scripts + values for upstream mosip/keycloak (chart lives in mosip-helm)
├── local-dev-setup/AGENTS.md      # laptop Keycloak 26: Postgres :5456, Keycloak :8180/auth
├── .github/AGENTS.md              # CI
├── realm.json
├── README.md
└── LICENSE
```

## Pins

- `deploy/install.sh` installs chart `mosip/keycloak` **7.1.18** with image `mosipqa/mosip-keycloak-26:develop` (Keycloak 26.8.3, context `/auth`). Also `python:3.7`. Postgres `mosipid/postgresql:14.2.0-debian-10-r70`.
- Develop: `mosipqa/mosip-keycloak-26:develop`, `mosipqa/keycloak-init:develop`. Release: `mosipid/…:1.3.0`.
- `keycloak-quarkus/` is that 26.8.3 image (`quay.io/keycloak/keycloak:26.8.3`). It accepts the existing `KEYCLOAK_*` env names.
- No `mosipid/mosip-keycloak`. Do not use `start-dev`. Admin CLI on the 26 image is `/opt/keycloak/bin/kcadm.sh`.

## Commands

```shell
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
docker build -t REG/keycloak-init:tag ./keycloak-init
```

`keycloak-init/`: `python3 keycloak_init.py URL USER '<password>' input.yaml` (4 positionals; password lands on argv). Image entrypoint expands `$KEYCLOAK_*` unquoted. `helm/keycloak-init/`: `helm dependency update && helm lint .`

No unit tests. CI checks only `helm/keycloak-init/**`.

## Local IAM

Laptop loop is `local-dev-setup/` (`run-local.bat` or `bash run-local.sh`): `up`, `run`, `init`, `smoke`. 16 → 26 data: `local-dev-setup/migration.md` and `migrate`. Postgres `:5456`, Keycloak host `:8180` mapped to container `:8080/auth`, admin `admin` / `admin`. Init inside Compose uses `http://keycloak:8080/auth/`. Do not point `deploy/install.sh` at this stack. Host port 8180 leaves pre-registration mock-smtp on `:8080`.

## Rules

1. One module per change. The Keycloak 26 theme is `keycloak-quarkus/theme`.
2. Placeholders only in `deploy/*.sh`, `deploy/*.yaml`, `keycloak-init/input.yaml`. No live hosts or secrets.
3. Chart pin stays `mosip/keycloak` **7.1.18**. The 26 image is selected in `deploy/install.sh`.
4. The 26 image does not read `KEYCLOAK_EXTRA_ARGS`. Export a realm with `/opt/keycloak/bin/kc.sh export`.
5. `install.sh` stops while `istio-addons-values.yaml` host is `iam.sandbox.xyz.net`. Edit the file first. `istio-injection=disabled` is intentional.
6. Branch from `develop`. `git commit -s`. Issues: https://github.com/mosip/keycloak/issues. Guide: https://docs.mosip.io/1.2.0/community/code-contributions.
7. Behavior missing from this repo is upstream Keycloak or the base image.
