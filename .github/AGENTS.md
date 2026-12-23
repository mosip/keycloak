# .github/

Parent: `../AGENTS.md`. kattu workflows. No theme/Dockerfile tests. Branch `develop`. `git commit -s`.

```text
.github/
├── keys/                            # GPG; do not print
└── workflows/
    ├── push-trigger.yml             # build keycloak-init + mosip-keycloak-26
    ├── chart-lint-publish.yml       # helm/**
    ├── verify-keycloak-init.yml     # helm/keycloak-init/**
    ├── tag.yml
    └── use-pr-linker.yml
```
