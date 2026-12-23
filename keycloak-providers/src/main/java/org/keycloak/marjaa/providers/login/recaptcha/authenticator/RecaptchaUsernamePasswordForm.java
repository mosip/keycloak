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
 * Username and password form that also checks a Google reCAPTCHA response.
 *
 * <p>Provider id {@code recaptcha-u-p-form}, created by
 * {@link RecaptchaUsernamePasswordFormFactory}. The authenticator config uses
 * the same keys as the old {@code recaptcha-login.jar}:
 * {@code site.key}, {@code secret}, and {@code useRecaptchaNet}.
 *
 * <p>The login theme reads form attributes {@code recaptchaRequired} and
 * {@code recaptchaSiteKey}, and loads {@code https://www.google.com/recaptcha/api.js}
 * (or {@code recaptcha.net} when configured). Verification posts
 * {@code secret}, {@code response}, and {@code remoteip} to
 * {@code /recaptcha/api/siteverify}. Password validation runs only after
 * Google reports {@code success}.
 */
public class RecaptchaUsernamePasswordForm extends UsernamePasswordForm {

    /**
     * Verifies the captcha token, then delegates to the username-password form.
     *
     * <p>On failure the challenge uses error {@code recaptchaNotConfigured}
     * when {@code site.key} or {@code secret} is blank, and
     * {@code recaptchaFailed} otherwise. The field name is
     * {@code g-recaptcha-response}. The failure code is
     * {@link AuthenticationFlowError#INVALID_CREDENTIALS}, matching the old provider.
     *
     * @param context current browser authentication context
     */
    @Override
    public void action(AuthenticationFlowContext context) {
        if (!verify(context)) {
            String siteKey = config(context, "site.key");
            String secret = config(context, "secret");
            String error = siteKey.isBlank() || secret.isBlank() ? "recaptchaNotConfigured" : "recaptchaFailed";
            context.failureChallenge(AuthenticationFlowError.INVALID_CREDENTIALS, challenge(context, error, "g-recaptcha-response"));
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
     * <p>Sets the form error {@code recaptchaNotConfigured} and returns
     * without the widget when {@code site.key} or {@code secret} is blank.
     * Otherwise sets {@code recaptchaRequired} and {@code recaptchaSiteKey},
     * and adds the reCAPTCHA script for {@link #host(AuthenticationFlowContext)}
     * and {@link #language(AuthenticationFlowContext)}.
     *
     * @param context current authentication context
     * @param forms login form being built
     */
    private void attach(AuthenticationFlowContext context, LoginFormsProvider forms) {
        String siteKey = config(context, "site.key");
        String secret = config(context, "secret");
        if (siteKey.isBlank() || secret.isBlank()) {
            forms.setError("recaptchaNotConfigured");
            return;
        }
        forms.setAttribute("recaptchaRequired", Boolean.TRUE);
        forms.setAttribute("recaptchaSiteKey", siteKey);
        forms.addScript("https://www." + host(context) + "/recaptcha/api.js?hl=" + language(context));
    }

    /**
     * Calls the reCAPTCHA siteverify endpoint with the posted token.
     *
     * <p>Returns {@code false} when {@code secret} or {@code g-recaptcha-response}
     * is missing, when the HTTP call fails, or when the JSON body does not
     * contain {@code success=true}. The request body is
     * {@code secret}, {@code response}, and {@code remoteip} when the client
     * address is present.
     *
     * @param context current authentication context
     * @return {@code true} only when Google accepts the token
     */
    private boolean verify(AuthenticationFlowContext context) {
        String secret = config(context, "secret");
        String captcha = context.getHttpRequest().getDecodedFormParameters().getFirst("g-recaptcha-response");
        if (secret.isBlank() || captcha == null || captcha.isBlank()) {
            return false;
        }
        try {
            String body = "secret=" + url(secret) + "&response=" + url(captcha);
            String remote = context.getConnection().getRemoteAddr();
            if (remote != null && !remote.isBlank()) {
                body = body + "&remoteip=" + url(remote);
            }
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://www." + host(context) + "/recaptcha/api/siteverify"))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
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
     * @return {@code recaptcha.net} when {@code useRecaptchaNet} is the string
     *         {@code true}; otherwise {@code google.com}
     */
    private static String host(AuthenticationFlowContext context) {
        return "true".equals(config(context, "useRecaptchaNet")) ? "recaptcha.net" : "google.com";
    }

    /**
     * Language tag passed to the reCAPTCHA script as {@code hl}.
     *
     * <p>Uses the locale resolved for the current user. Falls back to
     * {@code en} when the user is not known yet or locale resolution throws.
     *
     * @param context current authentication context
     * @return a BCP 47 language tag
     */
    private static String language(AuthenticationFlowContext context) {
        try {
            return context.getSession().getContext().resolveLocale(context.getUser()).toLanguageTag();
        } catch (Exception ex) {
            return "en";
        }
    }

    /**
     * Reads one authenticator-config value.
     *
     * @param context current authentication context
     * @param key config key, one of {@code site.key}, {@code secret}, {@code useRecaptchaNet}
     * @return the stored value, or {@code ""} when the execution has no config or the key is absent
     */
    private static String config(AuthenticationFlowContext context, String key) {
        AuthenticatorConfigModel model = context.getAuthenticatorConfig();
        if (model == null || model.getConfig() == null) {
            return "";
        }
        String value = model.getConfig().get(key);
        return value == null ? "" : value;
    }

    /**
     * Encodes a siteverify form field with UTF-8.
     *
     * @param value raw secret, captcha token, or client address
     * @return the application/x-www-form-urlencoded value
     */
    private static String url(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
