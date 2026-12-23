# keycloak-providers/

Parent: `../AGENTS.md`. Java 21 Maven module. This is the source of `mosip-keycloak-providers.jar`. The jar under `target/` is build output and is not committed.

```text
keycloak-providers/
├── pom.xml                                          # release 21, Keycloak 26.8.3, provided scope
└── src/main/java/
    ├── info/mosip/keycloak/provider/
    │   ├── CustomRegistrationProfile.java           # provider id registration-profile-action
    │   └── SessionStateMapper.java                  # provider id oidc-session-state-mapper
    └── org/keycloak/marjaa/providers/login/recaptcha/authenticator/
        ├── RecaptchaUsernamePasswordForm.java       # provider id recaptcha-u-p-form
        └── RecaptchaUsernamePasswordFormFactory.java
```

`src/main/resources/META-INF/services/` registers those three provider ids. The image build in `../keycloak-quarkus/Dockerfile` compiles this module.

```bash
mvn -B -DskipTests package
```
