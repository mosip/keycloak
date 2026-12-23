FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY keycloak-providers/pom.xml .
COPY keycloak-providers/src ./src
RUN mvn -B -DskipTests package

FROM quay.io/keycloak/keycloak:26.8.3 AS builder
ARG SOURCE
ARG COMMIT_HASH
ARG COMMIT_ID
ARG BUILD_TIME
LABEL source=${SOURCE}
LABEL commit_hash=${COMMIT_HASH}
LABEL commit_id=${COMMIT_ID}
LABEL build_time=${BUILD_TIME}

COPY --from=build --chown=keycloak:keycloak /src/target/mosip-keycloak-providers.jar /opt/keycloak/providers/mosip-keycloak-providers.jar
COPY --chown=keycloak:keycloak keycloak-quarkus/theme/mosip /opt/keycloak/themes/mosip

ENV KC_DB=postgres \
    KC_HTTP_RELATIVE_PATH=/auth \
    KC_HEALTH_ENABLED=true \
    KC_FEATURES=token-exchange,admin-fine-grained-authz
RUN /opt/keycloak/bin/kc.sh build

FROM quay.io/keycloak/keycloak:26.8.3
COPY --from=builder /opt/keycloak/ /opt/keycloak/
COPY --chown=keycloak:keycloak keycloak-quarkus/entrypoint.sh /opt/keycloak/bin/mosip-entrypoint.sh
USER root
RUN chmod +x /opt/keycloak/bin/mosip-entrypoint.sh
USER keycloak
ENV KC_HTTP_ENABLED=true
ENTRYPOINT ["/opt/keycloak/bin/mosip-entrypoint.sh"]
