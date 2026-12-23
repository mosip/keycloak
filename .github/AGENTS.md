# .github/

Parent: `../AGENTS.md`. Workflows call reusable `mosip/kattu` workflows. No test covers themes or Dockerfiles.

```text
.github/
├── keys/                              # MOSIP GPG material for release tooling; do not print or replace
└── workflows/
    ├── push-trigger.yml               # build/push init and mosip-keycloak-26; master, develop, 1.*, release*, MOSIP*, PRs
    ├── chart-lint-publish.yml         # helm/** lint; publish mosip-helm gh-pages on release or dispatch
    ├── verify-keycloak-init.yml       # helm/keycloak-init/** → verify values.yaml
    ├── tag.yml                        # repo tagging / release
    └── use-pr-linker.yml              # link PR to issues
```

New work branches from `develop`. `git commit -s`.
