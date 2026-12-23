# keycloak-providers/

Parent: `../AGENTS.md`. Java 21, KC 26.8.3, provided SPI. `target/` not committed.

```text
keycloak-providers/
├── pom.xml
└── src/main/
    ├── java/
    │   ├── info/mosip/keycloak/provider/
    │   │   ├── CustomRegistrationProfile.java    # registration-profile-action
    │   │   └── SessionStateMapper.java           # oidc-session-state-mapper
    │   └── org/keycloak/marjaa/providers/login/recaptcha/authenticator/
    │       ├── RecaptchaUsernamePasswordForm.java
    │       └── RecaptchaUsernamePasswordFormFactory.java  # recaptcha-u-p-form
    └── resources/META-INF/services/              # those 3 ids
```

```bash
mvn -B -DskipTests package
```
