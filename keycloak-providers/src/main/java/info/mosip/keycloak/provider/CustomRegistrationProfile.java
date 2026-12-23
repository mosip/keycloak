package info.mosip.keycloak.provider;

import jakarta.ws.rs.core.MultivaluedMap;
import org.keycloak.authentication.FormAction;
import org.keycloak.authentication.FormActionFactory;
import org.keycloak.authentication.FormContext;
import org.keycloak.authentication.ValidationContext;
import org.keycloak.events.Details;
import org.keycloak.events.Errors;
import org.keycloak.models.AuthenticationExecutionModel.Requirement;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.KeycloakSessionFactory;
import org.keycloak.models.RoleModel;
import org.keycloak.models.UserModel;
import org.keycloak.models.utils.FormMessage;
import org.keycloak.provider.ProviderConfigProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Registration form action for the partner-management (PMS) self-sign-up page.
 *
 * <p>This class is both the {@link FormAction} runtime and the
 * {@link FormActionFactory}. Keycloak loads it by SPI id
 * {@link #PROVIDER_ID} ({@code registration-profile-action}). The admin
 * console label is {@code PMS Profile Validation}.
 *
 * <p>It replaces the WildFly jar {@code spi-keycloak.jar}
 * ({@code io.mosip:spi-keycloak:1.0}), which cannot load on Keycloak 26.
 * Init YAML and imported 16 realms keep the same provider id so the
 * registration flow does not need a new execution name.
 *
 * <p>{@link #validate(ValidationContext)} requires partner type, phone,
 * organization name, address, username, and email. Email must match
 * {@link #EMAIL_PATTERN} and must be unique in the realm. Usernames may not
 * contain whitespace. {@link #success(FormContext)} grants the realm role
 * only when {@code partnerType} is in {@link #ALLOWED_PARTNER_TYPES}.
 *
 * <p>Partner fields are drawn by the MOSIP login theme ({@code register.ftl}),
 * not by {@link #buildPage}. Config properties are unused; checks are fixed
 * in this class.
 */
public class CustomRegistrationProfile implements FormAction, FormActionFactory {

    /**
     * SPI id in {@code META-INF/services/org.keycloak.authentication.FormActionFactory}.
     * Init YAML, Helm values, and {@code migrate.py} look up this id. Do not rename.
     */
    public static final String PROVIDER_ID = "registration-profile-action";

    /**
     * HTML form name for partner type ({@code DEVICE_PROVIDER}, {@code AUTH_PARTNER}, …).
     * Must match the MOSIP register theme field.
     */
    private static final String FIELD_PARTNER_TYPE = "user.attributes.partnerType";

    /**
     * HTML form name for the partner phone number attribute.
     */
    private static final String FIELD_PHONE = "user.attributes.phoneNumber";

    /**
     * HTML form name for the organization name attribute.
     */
    private static final String FIELD_ORGANIZATION = "user.attributes.organizationName";

    /**
     * HTML form name for the postal / street address attribute.
     */
    private static final String FIELD_ADDRESS = "user.attributes.address";

    /**
     * Built-in Keycloak username field (not {@code user.attributes.username}).
     */
    private static final String FIELD_USERNAME = "username";

    /**
     * Built-in Keycloak email field.
     */
    private static final String FIELD_EMAIL = "email";

    /**
     * Form field used only to attach the “no spaces in username” error, matching
     * the 16 provider message target.
     */
    private static final String FIELD_USERNAME_ATTR = "user.attributes.username";

    /**
     * Realm roles this action may grant. Any other {@code partnerType} (including
     * admin role names) is rejected on validate and ignored on success.
     */
    private static final Set<String> ALLOWED_PARTNER_TYPES = Set.of(
            "DEVICE_PROVIDER",
            "FTM_PROVIDER",
            "AUTH_PARTNER",
            "CREDENTIAL_PARTNER",
            "ABIS_PARTNER",
            "SDK_PARTNER");

    /**
     * Email shape accepted by the 16 provider. Local part allows common special
     * characters; domain is dot-separated labels. No whitespace.
     */
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[a-zA-Z0-9!#$%&'*+/=?^_`{|}~.-]+@[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)*");

    /**
     * Requirement options in the admin console for this execution: on for every
     * registration, or disabled.
     */
    private static final Requirement[] REQUIREMENT_CHOICES = {Requirement.REQUIRED, Requirement.DISABLED};

    /**
     * Keycloak instantiates the factory via the default constructor, then
     * {@link #create(KeycloakSession)} for each request. No fields are stored
     * on the instance.
     */
    public CustomRegistrationProfile() {
    }

    /**
     * Adds nothing to the registration page. Partner inputs come from the MOSIP
     * login theme, not from this action.
     *
     * @param context current registration form context; unused
     * @param form login form builder; unused
     */
    @Override
    public void buildPage(FormContext context, org.keycloak.forms.login.LoginFormsProvider form) {
    }

    /**
     * Validates the partner registration form and stops the flow on the first
     * set of field errors.
     *
     * <p>Sets event detail {@code REGISTER_METHOD=form}. Blank partner type,
     * phone, organization, address, and username each add a {@link FormMessage}.
     * Email must be present, match {@link #EMAIL_PATTERN}, and not already exist
     * on another user. A username containing whitespace is reported on
     * {@link #FIELD_USERNAME_ATTR}. Non-empty errors call
     * {@link ValidationContext#validationError}; otherwise
     * {@link ValidationContext#success()}.
     *
     * @param context validation context for the current registration attempt
     */
    @Override
    public void validate(ValidationContext context) {
        /** Decoded {@code application/x-www-form-urlencoded} fields from the POST. */
        MultivaluedMap<String, String> form = context.getHttpRequest().getDecodedFormParameters();
        /** Accumulated field errors; empty means the form is accepted. */
        List<FormMessage> errors = new ArrayList<FormMessage>();
        context.getEvent().detail(Details.REGISTER_METHOD, "form");

        require(form, FIELD_PARTNER_TYPE, "Please specify partnerType", errors);
        /** Submitted partner type; must be in {@link #ALLOWED_PARTNER_TYPES}. */
        String partnerType = value(form, FIELD_PARTNER_TYPE);
        if (!partnerType.isBlank() && !ALLOWED_PARTNER_TYPES.contains(partnerType)) {
            errors.add(new FormMessage(FIELD_PARTNER_TYPE, "Please specify partnerType"));
        }
        require(form, FIELD_PHONE, "Please specify phoneNumber", errors);
        require(form, FIELD_ORGANIZATION, "Please specify organizationName", errors);
        require(form, FIELD_ADDRESS, "Please specify address", errors);
        require(form, FIELD_USERNAME, "Please specify username", errors);

        /** Trimmed email, or {@code ""} when the field was omitted. */
        String email = value(form, FIELD_EMAIL);
        if (email.isBlank()) {
            errors.add(new FormMessage(FIELD_EMAIL, "Please specify email"));
        } else if (!EMAIL_PATTERN.matcher(email).matches()) {
            errors.add(new FormMessage(FIELD_EMAIL, "Please specify valid email"));
        } else if (context.getSession().users().getUserByEmail(context.getRealm(), email) != null) {
            errors.add(new FormMessage(FIELD_EMAIL, "email already exists"));
        }

        if (value(form, FIELD_USERNAME).matches(".*\\s.*")) {
            errors.add(new FormMessage(FIELD_USERNAME_ATTR, "Username should not contain spaces"));
        }

        if (!errors.isEmpty()) {
            context.error(Errors.INVALID_REGISTRATION);
            context.validationError(form, errors);
            return;
        }
        context.success();
    }

    /**
     * Grants the realm role named by the submitted partner type.
     *
     * <p>No-op when the user is missing, {@code partnerType} is blank, not in
     * {@link #ALLOWED_PARTNER_TYPES}, or the realm has no role of that name.
     *
     * @param context form context after a successful registration
     */
    @Override
    public void success(FormContext context) {
        /** Newly created user, or {@code null} if Keycloak has not attached one yet. */
        UserModel user = context.getUser();
        if (user == null) {
            return;
        }
        /** Partner type string copied from the form; also the realm role name. */
        String partnerType = value(context.getHttpRequest().getDecodedFormParameters(), FIELD_PARTNER_TYPE);
        if (!ALLOWED_PARTNER_TYPES.contains(partnerType)) {
            return;
        }
        /** Realm role with id equal to {@code partnerType}, or {@code null}. */
        RoleModel role = context.getRealm().getRole(partnerType);
        if (role != null) {
            user.grantRole(role);
        }
    }

    /**
     * Appends {@code message} when {@code field} is missing or blank.
     *
     * @param form decoded registration form parameters
     * @param field form field name, including {@code user.attributes.} when needed
     * @param message text shown next to that field
     * @param errors list that receives the message; never {@code null}
     */
    private static void require(MultivaluedMap<String, String> form, String field, String message, List<FormMessage> errors) {
        if (value(form, field).isBlank()) {
            errors.add(new FormMessage(field, message));
        }
    }

    /**
     * First submitted value for {@code field}, or an empty string when absent.
     * Callers may use {@link String#isBlank()} without a null check.
     *
     * @param form decoded registration form parameters
     * @param field form field name
     * @return the first value, or {@code ""} when the field was not submitted
     */
    private static String value(MultivaluedMap<String, String> form, String field) {
        /** Raw first value from the map; {@code null} means the key was missing. */
        String raw = form.getFirst(field);
        return raw == null ? "" : raw;
    }

    /**
     * Whether this action needs an existing user. Registration creates the user
     * after validate, so this returns {@code false}.
     *
     * @return always {@code false}
     */
    @Override
    public boolean requiresUser() {
        return false;
    }

    /**
     * Per-user “is this authenticator configured” hook. Unused for a
     * registration form action; the flow selects the execution.
     *
     * @param session current session; unused
     * @param realm current realm; unused
     * @param user user being registered; unused
     * @return always {@code false}
     */
    @Override
    public boolean configuredFor(KeycloakSession session, org.keycloak.models.RealmModel realm, UserModel user) {
        return false;
    }

    /**
     * Does not add a required action. Role grant is {@link #success(FormContext)}.
     *
     * @param session current session; unused
     * @param realm current realm; unused
     * @param user user being registered; unused
     */
    @Override
    public void setRequiredActions(KeycloakSession session, org.keycloak.models.RealmModel realm, UserModel user) {
    }

    /**
     * New action instance per request. The class holds no session state.
     *
     * @param session current session; unused
     * @return a new {@code CustomRegistrationProfile}
     */
    @Override
    public FormAction create(KeycloakSession session) {
        return new CustomRegistrationProfile();
    }

    /**
     * Server-level {@code spi} config. Partner checks are compiled in; nothing
     * is read from {@code keycloak.conf}.
     *
     * @param config Keycloak config scope; unused
     */
    @Override
    public void init(org.keycloak.Config.Scope config) {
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
     * Releases nothing. {@link #EMAIL_PATTERN} is static.
     */
    @Override
    public void close() {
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
     * @return {@code PMS Profile Validation}
     */
    @Override
    public String getDisplayType() {
        return "PMS Profile Validation";
    }

    /**
     * Admin-console grouping category. {@code null} keeps this with other
     * registration form actions.
     *
     * @return always {@code null}
     */
    @Override
    public String getReferenceCategory() {
        return null;
    }

    /**
     * Whether the admin console may attach an execution config. Returns
     * {@code true} for compatibility with the 16 provider;
     * {@link #getConfigProperties()} is empty and validate does not read config.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isConfigurable() {
        return true;
    }

    /**
     * Requirement values offered when this execution is added to a registration
     * form flow.
     *
     * @return {@link #REQUIREMENT_CHOICES} (required or disabled)
     */
    @Override
    public Requirement[] getRequirementChoices() {
        return REQUIREMENT_CHOICES;
    }

    /**
     * Whether the console may treat the action as user-setup capable. No
     * required action is added; kept {@code true} to match the 16 SPI.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isUserSetupAllowed() {
        return true;
    }

    /**
     * Help text shown in the admin console. Wording matches the 16 provider;
     * {@link #validate(ValidationContext)} also checks partner attributes and
     * username spaces.
     *
     * @return the admin-console help string
     */
    @Override
    public String getHelpText() {
        return "Validates email, first name, and last name attributes and stores them in user data.";
    }

    /**
     * Admin-console config schema. {@code null} means no properties (same as
     * an empty list for this SPI).
     *
     * @return always {@code null}
     */
    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return null;
    }
}
