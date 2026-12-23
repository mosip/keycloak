# AGENTS.md

MOSIP IAM packaging. Does not build Keycloak. Open only the `AGENTS.md` in the folder you edit.

```text
./
├── keycloak-providers/          # Java 21 → mosip-keycloak-providers.jar
├── keycloak-quarkus/            # 26.8.3 image + theme/mosip → mosip-keycloak-26
├── keycloak-init/               # python:3.7 admin REST; fresh realm only
├── helm/keycloak-init/          # K8s Job; only CI-verified path
├── deploy/                      # chart mosip/keycloak 7.1.18 + init scripts
├── local-dev-setup/             # laptop :5456 postgres, :8180/auth
├── .github/                     # kattu CI
├── realm.json
├── README.md                    # index
└── LICENSE
```

**Pins:** image `mosipqa/mosip-keycloak-26:develop` (KC 26.8.3, `/auth`). Init `mosipqa/keycloak-init:develop`. Release `mosipid/…:1.3.0`. Chart **7.1.18**. Postgres `mosipid/postgresql:14.2.0-debian-10-r70`. No `mosipid/mosip-keycloak`. No `start-dev`. `kcadm`: `/opt/keycloak/bin/kcadm.sh`. No `KEYCLOAK_EXTRA_ARGS`. Export: `/opt/keycloak/bin/kc.sh export`.

```shell
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
docker build -t REG/keycloak-init:tag ./keycloak-init
```

**Local:** `local-dev-setup/` `run-local.bat|sh` → `up` `run` `init|migrate` `smoke` `test`. Init URL `http://keycloak:8080/auth/`. Do not point `deploy/install.sh` here.

**Rules:** 1 module/change. Theme = `keycloak-quarkus/theme`. Placeholders only (`deploy/*`, `keycloak-init/input.yaml`). `install.sh` blocks on `iam.sandbox.xyz.net`. `istio-injection=disabled` ok. Branch `develop`. `git commit -s`. Missing behavior = upstream KC.
