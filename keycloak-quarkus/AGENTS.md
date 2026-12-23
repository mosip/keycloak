# keycloak-quarkus/

Parent: `../AGENTS.md`. Keycloak 26.8.3 image. `install.sh` deploys `mosipqa/mosip-keycloak-26:develop`. 16.1.1 → 26: `migration.md`. How-to: `README.md`.

```text
keycloak-quarkus/
├── Dockerfile                         # builds ../keycloak-providers, then quay.io/keycloak/keycloak:26.8.3
├── entrypoint.sh                      # maps KEYCLOAK_* onto KC_*; hostname strict off when unset
├── README.md
├── migration.md                       # 16.1.1 WildFly → 26.8.3
└── theme/mosip/                       # login parent=keycloak; admin parent=keycloak.v2; account parent=keycloak.v3
    ├── login/                         # FTL: captcha, RTL, partner fields, MOSIP logo
    ├── account/                       # child of keycloak.v3 (16 PF1 account cannot boot)
    ├── admin/                         # child of keycloak.v2 (16 AngularJS admin cannot boot)
    └── email/theme.properties
```

`KC_HTTP_RELATIVE_PATH=/auth` is baked at build, with `token-exchange` and `admin-fine-grained-authz`. Provider ids: `registration-profile-action`, `recaptcha-u-p-form`. Captcha config keys stay `site.key`, `secret`, `useRecaptchaNet`. The entrypoint runs `start --optimized` and maps `KEYCLOAK_*` onto `KC_*`.

Provider source is `../keycloak-providers` (Java 21). Build from the repo root so that module is in the Docker context:

```bash
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
```
