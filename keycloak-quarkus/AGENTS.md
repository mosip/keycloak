# keycloak-quarkus/

Parent: `../AGENTS.md`. Image `mosipqa/mosip-keycloak-26:develop`. 16→26: `migration.md`.

```text
keycloak-quarkus/
├── Dockerfile          # builds ../keycloak-providers then quay.io/keycloak/keycloak:26.8.3
├── entrypoint.sh       # KEYCLOAK_* → KC_*; start --optimized
├── README.md
├── migration.md
└── theme/mosip/
    ├── login/          # parent=keycloak; FTL captcha RTL partner
    ├── account/        # parent=keycloak.v3
    ├── admin/          # parent=keycloak.v2
    └── email/
```

Build from **repo root**. `/auth` baked. Features: `token-exchange,admin-fine-grained-authz`. Captcha keys: `site.key` `secret` `useRecaptchaNet`.

```bash
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
```
