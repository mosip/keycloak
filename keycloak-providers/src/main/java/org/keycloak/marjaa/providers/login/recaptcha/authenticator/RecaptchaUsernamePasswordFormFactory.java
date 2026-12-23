package org.keycloak.marjaa.providers.login.recaptcha.authenticator;

import org.keycloak.Config;
import org.keycloak.authentication.Authenticator;
import org.keycloak.authentication.AuthenticatorFactory;
import org.keycloak.models.AuthenticationExecutionModel.Requirement;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.provider.ProviderConfigProperty;

import java.util.Arrays;
import java.util.List;

/**
 * Factory for the login captcha authenticator {@link RecaptchaUsernamePasswordForm}.
 *
 * <p>Provider id {@link #PROVIDER_ID} ({@code recaptcha-u-p-form}), registered in
 * {@code META-INF/services/org.keycloak.authentication.AuthenticatorFactory}.
 * The admin console label is {@code Recaptcha Username Password Form}.
 *
 * <p>This is the Keycloak 26 port of {@code recaptcha-login.jar}. Init writes
 * execution config alias {@code ctk-captcha} with keys {@link #SITE_KEY},
 * {@link #SECRET}, and {@link #USE_RECAPTCHA_NET}. Those names must stay stable
 * so existing YAML and env ({@code ctk-captcha-site-key},
 * {@code ctk-captcha-secret-key}) keep working.
 *
 * <p>Laptop {@code init} uses placeholder Google keys so the execution exists;
 * live keys belong on the cluster Job, not in git.
 */
public class RecaptchaUsernamePasswordFormFactory implements AuthenticatorFactory {

    /**
     * SPI id stored on the authentication execution. Browser flows created by
     * init select the provider with this id. Do not rename.
     */
    public static final String PROVIDER_ID = "recaptcha-u-p-form";

    /**
     * Authenticator-config map key for the public Google reCAPTCHA site key.
     * Read by {@link RecaptchaUsernamePasswordForm} as {@code site.key}.
     */
    public static final String SITE_KEY = "site.key";

    /**
     * Authenticator-config map key for the Google reCAPTCHA secret.
     * Sent to {@code /recaptcha/api/siteverify}; never rendered on the page.
     */
    public static final String SECRET = "secret";

    /**
     * Authenticator-config map key. When the string {@code true}, scripts and
     * siteverify use {@code recaptcha.net} instead of {@code google.com}.
     */
    public static final String USE_RECAPTCHA_NET = "useRecaptchaNet";

    /**
     * Requirement options in the admin console: required, alternative, or
     * disabled on a browser flow.
     */
    private static final Requirement[] REQUIREMENT_CHOICES = {
            Requirement.REQUIRED, Requirement.ALTERNATIVE, Requirement.DISABLED
    };

    /**
     * Site-key property shown on the execution config form.
     */
    private static final ProviderConfigProperty PROP_SITE_KEY = new ProviderConfigProperty(
            SITE_KEY,
            "Recaptcha Site Key",
            "Google Recaptcha Site Key",
            ProviderConfigProperty.STRING_TYPE,
            null);

    /**
     * Secret property shown on the execution config form.
     */
    private static final ProviderConfigProperty PROP_SECRET = new ProviderConfigProperty(
            SECRET,
            "Recaptcha Secret",
            "Google Recaptcha Secret",
            ProviderConfigProperty.STRING_TYPE,
            null);

    /**
     * Host-switch property; stored as boolean, read as the string {@code true}.
     */
    private static final ProviderConfigProperty PROP_USE_RECAPTCHA_NET = new ProviderConfigProperty(
            USE_RECAPTCHA_NET,
            "use recaptcha.net",
            "Use recaptcha.net? (or else google.com)",
            ProviderConfigProperty.BOOLEAN_TYPE,
            null);

    /**
     * Keycloak instantiates the factory via the default constructor. Config
     * lives on the execution, not on this object.
     */
    public RecaptchaUsernamePasswordFormFactory() {
    }

    /**
     * SPI id stored on the authentication execution.
     *
     * @return {@link #PROVIDER_ID}
     */
    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    /**
     * Label in the admin console authentication flow editor.
     *
     * @return {@code Recaptcha Username Password Form}
     */
    @Override
    public String getDisplayType() {
        return "Recaptcha Username Password Form";
    }

    /**
     * Admin-console grouping. {@code password} lists this with username/password
     * forms.
     *
     * @return {@code password}
     */
    @Override
    public String getReferenceCategory() {
        return "password";
    }

    /**
     * Whether the execution has an authenticator config. Init fills
     * {@link #SITE_KEY}, {@link #SECRET}, and {@link #USE_RECAPTCHA_NET}.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isConfigurable() {
        return true;
    }

    /**
     * Requirement values offered when this execution is added to a browser flow.
     *
     * @return {@link #REQUIREMENT_CHOICES}
     */
    @Override
    public Requirement[] getRequirementChoices() {
        return REQUIREMENT_CHOICES;
    }

    /**
     * Whether the user must set something up. Captcha keys belong to the
     * execution, not to a user credential.
     *
     * @return always {@code false}
     */
    @Override
    public boolean isUserSetupAllowed() {
        return false;
    }

    /**
     * Help text in the admin console.
     *
     * @return a short description of username, password, and captcha
     */
    @Override
    public String getHelpText() {
        return "Validates a username and password from login form + google recaptcha";
    }

    /**
     * Config properties edited on the execution and read by
     * {@link RecaptchaUsernamePasswordForm}. Defaults are unset; init or the
     * environment must supply keys.
     *
     * @return site key, secret, and recaptcha.net switch, in that order
     */
    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return Arrays.asList(PROP_SITE_KEY, PROP_SECRET, PROP_USE_RECAPTCHA_NET);
    }

    /**
     * New authenticator per request. The instance reads config from the
     * execution on each call; it is not stored here.
     *
     * @param session current session; unused
     * @return a new {@link RecaptchaUsernamePasswordForm}
     */
    @Override
    public Authenticator create(KeycloakSession session) {
        return new RecaptchaUsernamePasswordForm();
    }

    /**
     * Server-level {@code spi} config. Keys live on the authentication
     * execution, not in {@code keycloak.conf}.
     *
     * @param config Keycloak config scope; unused
     */
    @Override
    public void init(Config.Scope config) {
    }

    /**
     * Hook after all providers load. No cross-provider wiring.
     *
     * @param factory session factory; unused
     */
    @Override
    public void postInit(KeycloakSessionFactory factory) {
    }

    /**
     * Releases nothing. No HTTP client is held on the factory.
     */
    @Override
    public void close() {
    }
}
