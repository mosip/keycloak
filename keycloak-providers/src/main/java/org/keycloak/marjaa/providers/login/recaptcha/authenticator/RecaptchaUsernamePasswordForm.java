package org.keycloak.marjaa.providers.login.recaptcha.authenticator;

import jakarta.ws.rs.core.MultivaluedMap;
import jakarta.ws.rs.core.Response;
import org.keycloak.authentication.AuthenticationFlowContext;
import org.keycloak.authentication.AuthenticationFlowError;
import org.keycloak.authentication.authenticators.browser.UsernamePasswordForm;
import org.keycloak.forms.login.LoginFormsProvider;
import org.keycloak.models.AuthenticatorConfigModel;
import org.keycloak.models.utils.FormMessage;
import org.keycloak.util.JsonSerialization;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Username and password form that also verifies a Google reCAPTCHA token.
 *
 * <p>Created by {@link RecaptchaUsernamePasswordFormFactory} (SPI id
 * {@code recaptcha-u-p-form}). Authenticator config keys match the old
 * {@code recaptcha-login.jar}: {@link RecaptchaUsernamePasswordFormFactory#SITE_KEY},
 * {@link RecaptchaUsernamePasswordFormFactory#SECRET}, and
 * {@link RecaptchaUsernamePasswordFormFactory#USE_RECAPTCHA_NET}.
 *
 * <p>The MOSIP login theme reads form attributes {@code recaptchaRequired} and
 * {@code recaptchaSiteKey}, and loads {@code https://www.google.com/recaptcha/api.js}
 * (or {@code recaptcha.net}). {@link #verify(AuthenticationFlowContext)} POSTs
 * {@code secret}, {@code response}, and {@code remoteip} to
 * {@code /recaptcha/api/siteverify}. {@link UsernamePasswordForm#action} runs
 * only after Google returns {@code success}.
 *
 * <p>This authenticator is used on the <strong>init</strong> browser flow
 * {@code Browser With Recaptcha}. An imported 16 default {@code browser} flow
 * typically has no login captcha.
 */
public class RecaptchaUsernamePasswordForm extends UsernamePasswordForm {

    /**
     * Posted form field that holds the Google widget token.
     */
    private static final String FIELD_G_RECAPTCHA_RESPONSE = "g-recaptcha-response";

    /**
     * Message key when {@code site.key} or {@code secret} is blank.
     */
    private static final String MSG_NOT_CONFIGURED = "recaptchaNotConfigured";

    /**
     * Message key when siteverify fails or the token is missing.
     */
    private static final String MSG_FAILED = "recaptchaFailed";

    /**
     * Login-form attribute: {@code true} when the widget should render.
     */
    private static final String ATTR_REQUIRED = "recaptchaRequired";

    /**
     * Login-form attribute: public site key passed to the widget.
     */
    private static final String ATTR_SITE_KEY = "recaptchaSiteKey";

    /**
     * Host used when {@link RecaptchaUsernamePasswordFormFactory#USE_RECAPTCHA_NET}
     * is not {@code true}.
     */
    private static final String HOST_GOOGLE = "google.com";

    /**
     * Host used when {@link RecaptchaUsernamePasswordFormFactory#USE_RECAPTCHA_NET}
     * is the string {@code true}.
     */
    private static final String HOST_RECAPTCHA_NET = "recaptcha.net";

    /**
     * {@code hl} query value when locale resolution fails (user unknown yet).
     */
    private static final String LANG_FALLBACK = "en";

    /**
     * Keycloak constructs this via {@link RecaptchaUsernamePasswordFormFactory#create}.
     * Config is read from the execution on each request.
     */
    public RecaptchaUsernamePasswordForm() {
    }

    /**
     * Verifies the captcha token, then delegates to the username-password form.
     *
     * <p>On failure the challenge uses {@link #MSG_NOT_CONFIGURED} when site key
     * or secret is blank, otherwise {@link #MSG_FAILED}. The field is
     * {@link #FIELD_G_RECAPTCHA_RESPONSE}. The flow error is
     * {@link AuthenticationFlowError#INVALID_CREDENTIALS}, matching the 16 provider.
     *
     * @param context current browser authentication context
     */
    @Override
    public void action(AuthenticationFlowContext context) {
        if (!verify(context)) {
            /** Public site key from execution config; blank means init placeholders were never replaced. */
            String siteKey = config(context, RecaptchaUsernamePasswordFormFactory.SITE_KEY);
            /** Private Google secret from execution config. */
            String secret = config(context, RecaptchaUsernamePasswordFormFactory.SECRET);
            /** Theme message key for the challenge. */
            String error = siteKey.isBlank() || secret.isBlank() ? MSG_NOT_CONFIGURED : MSG_FAILED;
            context.failureChallenge(
                    AuthenticationFlowError.INVALID_CREDENTIALS,
                    challenge(context, error, FIELD_G_RECAPTCHA_RESPONSE));
            return;
        }
        super.action(context);
    }

    /**
     * Renders the login page with the captcha widget and any posted form data.
     *
     * @param context current authentication context
     * @param formData posted fields to redisplay, or {@code null} on the first visit
     * @return the username-password login response
     */
    @Override
    protected Response challenge(AuthenticationFlowContext context, MultivaluedMap<String, String> formData) {
        /** Freemarker login form builder for this request. */
        LoginFormsProvider forms = context.form();
        if (formData != null && !formData.isEmpty()) {
            forms.setFormData(formData);
        }
        attach(context, forms);
        return forms.createLoginUsernamePassword();
    }

    /**
     * Renders the login page with a field or form error and the captcha widget.
     *
     * @param context current authentication context
     * @param error message key, or {@code null} when there is no error
     * @param field field the error belongs to; {@code null} means a form-level error
     * @return the username-password login response
     */
    @Override
    protected Response challenge(AuthenticationFlowContext context, String error, String field) {
        /** Freemarker login form builder for this request. */
        LoginFormsProvider forms = context.form();
        if (error != null) {
            if (field == null) {
                forms.setError(error);
            } else {
                forms.addError(new FormMessage(field, error));
            }
        }
        attach(context, forms);
        return forms.createLoginUsernamePassword();
    }

    /**
     * Puts the captcha site key and script on the login form.
     *
     * <p>Sets {@link #MSG_NOT_CONFIGURED} and skips the widget when site key or
     * secret is blank. Otherwise sets {@link #ATTR_REQUIRED} and
     * {@link #ATTR_SITE_KEY}, and adds the reCAPTCHA script for
     * {@link #host(AuthenticationFlowContext)} and
     * {@link #language(AuthenticationFlowContext)}.
     *
     * @param context current authentication context
     * @param forms login form being built
     */
    private void attach(AuthenticationFlowContext context, LoginFormsProvider forms) {
        /** Public site key rendered into the widget. */
        String siteKey = config(context, RecaptchaUsernamePasswordFormFactory.SITE_KEY);
        /** Secret required before showing the widget (must exist even though it is not shown). */
        String secret = config(context, RecaptchaUsernamePasswordFormFactory.SECRET);
        if (siteKey.isBlank() || secret.isBlank()) {
            forms.setError(MSG_NOT_CONFIGURED);
            return;
        }
        forms.setAttribute(ATTR_REQUIRED, Boolean.TRUE);
        forms.setAttribute(ATTR_SITE_KEY, siteKey);
        forms.addScript("https://www." + host(context) + "/recaptcha/api.js?hl=" + language(context));
    }

    /**
     * Calls the reCAPTCHA siteverify endpoint with the posted token.
     *
     * <p>Returns {@code false} when secret or {@link #FIELD_G_RECAPTCHA_RESPONSE}
     * is missing, when the HTTP call fails, or when the JSON body does not
     * contain {@code success=true}. The body is {@code secret}, {@code response},
     * and {@code remoteip} when the client address is present.
     *
     * @param context current authentication context
     * @return {@code true} only when Google accepts the token
     */
    private boolean verify(AuthenticationFlowContext context) {
        /** Google secret from execution config. */
        String secret = config(context, RecaptchaUsernamePasswordFormFactory.SECRET);
        /** Token from the browser widget; {@code null} if the field was not posted. */
        String captcha = context.getHttpRequest().getDecodedFormParameters().getFirst(FIELD_G_RECAPTCHA_RESPONSE);
        if (secret.isBlank() || captcha == null || captcha.isBlank()) {
            return false;
        }
        try {
            /** {@code application/x-www-form-urlencoded} body for siteverify. */
            String body = "secret=" + url(secret) + "&response=" + url(captcha);
            /** Client IP Keycloak saw; omitted from the body when blank. */
            String remote = context.getConnection().getRemoteAddr();
            if (remote != null && !remote.isBlank()) {
                body = body + "&remoteip=" + url(remote);
            }
            /** POST to Google (or recaptcha.net) siteverify. */
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://www." + host(context) + "/recaptcha/api/siteverify"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            /** Raw JSON body from Google; parsed for the {@code success} flag only. */
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            /** Parsed siteverify JSON; {@code success} must be JSON {@code true}. */
            Map<?, ?> parsed = JsonSerialization.readValue(response.body(), Map.class);
            return Boolean.TRUE.equals(parsed.get("success"));
        } catch (Exception ex) {
            return false;
        }
    }

    /**
     * Chooses the reCAPTCHA host from the authenticator config.
     *
     * @param context current authentication context
     * @return {@link #HOST_RECAPTCHA_NET} when {@code useRecaptchaNet} is the
     *         string {@code true}; otherwise {@link #HOST_GOOGLE}
     */
    private static String host(AuthenticationFlowContext context) {
        return "true".equals(config(context, RecaptchaUsernamePasswordFormFactory.USE_RECAPTCHA_NET))
                ? HOST_RECAPTCHA_NET
                : HOST_GOOGLE;
    }

    /**
     * Language tag passed to the reCAPTCHA script as {@code hl}.
     *
     * <p>Uses the locale resolved for the current user. Falls back to
     * {@link #LANG_FALLBACK} when the user is not known yet or resolution throws.
     *
     * @param context current authentication context
     * @return a BCP 47 language tag
     */
    private static String language(AuthenticationFlowContext context) {
        try {
            return context.getSession().getContext().resolveLocale(context.getUser()).toLanguageTag();
        } catch (Exception ex) {
            return LANG_FALLBACK;
        }
    }

    /**
     * Reads one authenticator-config value from the execution.
     *
     * @param context current authentication context
     * @param key config key ({@link RecaptchaUsernamePasswordFormFactory#SITE_KEY},
     *            {@link RecaptchaUsernamePasswordFormFactory#SECRET}, or
     *            {@link RecaptchaUsernamePasswordFormFactory#USE_RECAPTCHA_NET})
     * @return the stored value, or {@code ""} when the execution has no config
     *         or the key is absent
     */
    private static String config(AuthenticationFlowContext context, String key) {
        /** Execution config model; {@code null} when the flow has no config alias. */
        AuthenticatorConfigModel model = context.getAuthenticatorConfig();
        if (model == null || model.getConfig() == null) {
            return "";
        }
        /** Raw map value; {@code null} when the key was never set. */
        String value = model.getConfig().get(key);
        return value == null ? "" : value;
    }

    /**
     * Encodes a siteverify form field with UTF-8.
     *
     * @param value raw secret, captcha token, or client address
     * @return the {@code application/x-www-form-urlencoded} value
     */
    private static String url(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
