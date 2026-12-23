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
 * Factory for the login captcha authenticator.
 *
 * <p>Provider id {@code recaptcha-u-p-form}, registered in
 * {@code META-INF/services/org.keycloak.authentication.AuthenticatorFactory}.
 * The admin console shows it as {@code Recaptcha Username Password Form}.
 * Init writes the execution config alias {@code ctk-captcha} with keys
 * {@code site.key}, {@code secret}, and {@code useRecaptchaNet}. Those key
 * names match the old {@code recaptcha-login.jar} and must stay stable.
 */
public class RecaptchaUsernamePasswordFormFactory implements AuthenticatorFactory {

    /**
     * SPI id stored on the authentication execution. Browser flows created by
     * init select the provider with this id.
     */
    public static final String PROVIDER_ID = "recaptcha-u-p-form";

    /**
     * Requirements the admin console may assign. A browser flow can require
     * the form, offer it as an alternative, or disable it.
     */
    private static final Requirement[] REQUIREMENT_CHOICES = {
            Requirement.REQUIRED, Requirement.ALTERNATIVE, Requirement.DISABLED
    };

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
     * Label in the admin console authentication flow.
     *
     * @return {@code Recaptcha Username Password Form}
     */
    @Override
    public String getDisplayType() {
        return "Recaptcha Username Password Form";
    }

    /**
     * Groups this authenticator with the password forms in the admin console.
     *
     * @return {@code password}
     */
    @Override
    public String getReferenceCategory() {
        return "password";
    }

    /**
     * The execution has an authenticator config. Init fills
     * {@code site.key}, {@code secret}, and {@code useRecaptchaNet}.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isConfigurable() {
        return true;
    }

    /**
     * Requirements offered when this execution is added to a browser flow.
     *
     * @return {@link #REQUIREMENT_CHOICES}
     */
    @Override
    public Requirement[] getRequirementChoices() {
        return REQUIREMENT_CHOICES;
    }

    /**
     * The user has nothing to set up. The captcha keys belong to the execution,
     * not to a user credential.
     *
     * @return always {@code false}
     */
    @Override
    public boolean isUserSetupAllowed() {
        return false;
    }

    /**
     * Help text shown in the admin console.
     *
     * @return a short description of the username, password, and captcha check
     */
    @Override
    public String getHelpText() {
        return "Validates a username and password from login form + google recaptcha";
    }

    /**
     * Config properties edited on the execution and read by
     * {@link RecaptchaUsernamePasswordForm}.
     *
     * <p>{@code site.key} and {@code secret} are strings. {@code useRecaptchaNet}
     * is a boolean stored as the string {@code true} or {@code false}.
     * Defaults are unset; init or the environment must supply the keys.
     *
     * @return site key, secret, and recaptcha.net switch, in that order
     */
    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return Arrays.asList(
                new ProviderConfigProperty("site.key", "Recaptcha Site Key", "Google Recaptcha Site Key", ProviderConfigProperty.STRING_TYPE, null),
                new ProviderConfigProperty("secret", "Recaptcha Secret", "Google Recaptcha Secret", ProviderConfigProperty.STRING_TYPE, null),
                new ProviderConfigProperty("useRecaptchaNet", "use recaptcha.net", "Use recaptcha.net? (or else google.com)", ProviderConfigProperty.BOOLEAN_TYPE, null)
        );
    }

    /**
     * Returns a new authenticator. The instance reads its config from the
     * execution on each request.
     *
     * @param session current session; unused
     * @return a new {@link RecaptchaUsernamePasswordForm}
     */
    @Override
    public Authenticator create(KeycloakSession session) {
        return new RecaptchaUsernamePasswordForm();
    }

    /**
     * No server-level configuration. Keys live on the authentication execution.
     *
     * @param config Keycloak config scope; unused
     */
    @Override
    public void init(Config.Scope config) {
    }

    /**
     * No work after all providers are loaded.
     *
     * @param factory session factory; unused
     */
    @Override
    public void postInit(KeycloakSessionFactory factory) {
    }

    /**
     * Nothing to release.
     */
    @Override
    public void close() {
    }
}
