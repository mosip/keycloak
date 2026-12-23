# keycloak-quarkus

MOSIP image **mosip-keycloak-26**: `quay.io/keycloak/keycloak:26.8.3`, context `/auth`, MOSIP theme, `mosip-keycloak-providers.jar`.

| Doc | Contents |
|---|---|
| [migration.md](migration.md) | **16.1.1 WildFly → 26.8.3 Quarkus** (image, env, theme, SPI, data paths). Start here for an upgrade. |
| [../README.md](../README.md) | Repo overview |
| [../deploy/README.md](../deploy/README.md) | Cluster `install.sh` (chart 7.1.18) |
| [../local-dev-setup/README.md](../local-dev-setup/README.md) | Laptop Compose `:8180` |
| [../local-dev-setup/migration.md](../local-dev-setup/migration.md) | Laptop **16 data** import (Path A JSON, Path B dump) |

## Build

From the repository root (Docker context must include `keycloak-providers/`):

```sh
docker build -f keycloak-quarkus/Dockerfile -t REG/mosip-keycloak-26:tag .
```

Develop: `mosipqa/mosip-keycloak-26:develop`. Do not use `start-dev`. Admin CLI: `/opt/keycloak/bin/kcadm.sh`.
