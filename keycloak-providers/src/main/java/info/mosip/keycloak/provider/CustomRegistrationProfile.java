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
import java.util.regex.Pattern;

/**
 * Registration form action used by the partner-management sign-up page.
 *
 * <p>Provider id {@code registration-profile-action}, display name
 * {@code PMS Profile Validation}. This class is both the {@link FormAction}
 * and the {@link FormActionFactory}. It replaces the checks that shipped in
 * the WildFly {@code spi-keycloak.jar} ({@code io.mosip:spi-keycloak:1.0}).
 *
 * <p>On validate it requires partner type, phone number, organization name,
 * address, username, and email. Email must match {@link #EMAIL_PATTERN} and
 * must not already belong to a user in the realm. A username that contains
 * whitespace is rejected on the field {@code user.attributes.username}.
 * On success it grants the realm role whose name equals the submitted
 * {@code partnerType}.
 */
public class CustomRegistrationProfile implements FormAction, FormActionFactory {

    /**
     * SPI id registered in {@code META-INF/services/org.keycloak.authentication.FormActionFactory}.
     * Init YAML and existing realms refer to this id, so it must not change.
     */
    public static final String PROVIDER_ID = "registration-profile-action";

    /**
     * Email shape accepted by the old provider. Local part allows the common
     * special characters; the domain is labels separated by dots. No whitespace.
     */
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "[a-zA-Z0-9!#$%&'*+/=?^_`{|}~.-]+@[a-zA-Z0-9-]+(\\.[a-zA-Z0-9-]+)*");

    /**
     * Requirements the admin console may assign to this execution.
     * The action is either on for every registration or turned off.
     */
    private static final Requirement[] REQUIREMENT_CHOICES = {Requirement.REQUIRED, Requirement.DISABLED};

    /**
     * Adds nothing to the registration page. The partner fields are rendered
     * by the MOSIP login theme, not by this action.
     *
     * @param context current registration form context; unused
     * @param form login form builder; unused
     */
    @Override
    public void buildPage(FormContext context, org.keycloak.forms.login.LoginFormsProvider form) {
    }

    /**
     * Checks the partner registration form and stops the flow when a check fails.
     *
     * <p>Records {@code REGISTER_METHOD=form} on the event. Blank
     * {@code user.attributes.partnerType}, {@code user.attributes.phoneNumber},
     * {@code user.attributes.organizationName}, {@code user.attributes.address},
     * and {@code username} each add a field error. Email must be present, match
     * {@link #EMAIL_PATTERN}, and be unused in the realm. A username containing
     * whitespace is reported on {@code user.attributes.username}. Any error
     * calls {@code context.validationError}; otherwise {@code context.success()}.
     *
     * @param context validation context for the current registration attempt
     */
    @Override
    public void validate(ValidationContext context) {
        MultivaluedMap<String, String> form = context.getHttpRequest().getDecodedFormParameters();
        List<FormMessage> errors = new ArrayList<FormMessage>();
        context.getEvent().detail(Details.REGISTER_METHOD, "form");

        require(form, "user.attributes.partnerType", "Please specify partnerType", errors);
        require(form, "user.attributes.phoneNumber", "Please specify phoneNumber", errors);
        require(form, "user.attributes.organizationName", "Please specify organizationName", errors);
        require(form, "user.attributes.address", "Please specify address", errors);
        require(form, "username", "Please specify username", errors);

        String email = value(form, "email");
        if (email.isBlank()) {
            errors.add(new FormMessage("email", "Please specify email"));
        } else if (!EMAIL_PATTERN.matcher(email).matches()) {
            errors.add(new FormMessage("email", "Please specify valid email"));
        } else if (context.getSession().users().getUserByEmail(context.getRealm(), email) != null) {
            errors.add(new FormMessage("email", "email already exists"));
        }

        if (value(form, "username").matches(".*\\s.*")) {
            errors.add(new FormMessage("user.attributes.username", "Username should not contain spaces"));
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
     * <p>Does nothing when the user is missing, the partner type is blank,
     * or the realm has no role of that name. Expected names are the partner
     * types created by init, such as {@code DEVICE_PROVIDER} and
     * {@code AUTH_PARTNER}.
     *
     * @param context form context after a successful registration
     */
    @Override
    public void success(FormContext context) {
        UserModel user = context.getUser();
        if (user == null) {
            return;
        }
        String partnerType = value(context.getHttpRequest().getDecodedFormParameters(), "user.attributes.partnerType");
        RoleModel role = context.getRealm().getRole(partnerType);
        if (role != null) {
            user.grantRole(role);
        }
    }

    /**
     * Adds {@code message} when {@code field} is missing or blank.
     *
     * @param form decoded registration form parameters
     * @param field form field name, including the {@code user.attributes.} prefix when needed
     * @param message text shown next to that field
     * @param errors list that receives the message; never null
     */
    private static void require(MultivaluedMap<String, String> form, String field, String message, List<FormMessage> errors) {
        if (value(form, field).isBlank()) {
            errors.add(new FormMessage(field, message));
        }
    }

    /**
     * Returns the first submitted value for {@code field}, or an empty string
     * when the parameter is absent. Callers can use {@link String#isBlank()}
     * without a null check.
     *
     * @param form decoded registration form parameters
     * @param field form field name
     * @return the first value, or {@code ""} when the field was not submitted
     */
    private static String value(MultivaluedMap<String, String> form, String field) {
        String raw = form.getFirst(field);
        return raw == null ? "" : raw;
    }

    /**
     * This action does not need an existing user. It runs while the user is
     * being created.
     *
     * @return always {@code false}
     */
    @Override
    public boolean requiresUser() {
        return false;
    }

    /**
     * Not used for a registration form action. The execution is selected by
     * the flow, not by a per-user configuration check.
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
     * Adds no required action. Role grant happens in {@link #success(FormContext)}.
     *
     * @param session current session; unused
     * @param realm current realm; unused
     * @param user user being registered; unused
     */
    @Override
    public void setRequiredActions(KeycloakSession session, org.keycloak.models.RealmModel realm, UserModel user) {
    }

    /**
     * Returns a new action instance. The class holds no session state.
     *
     * @param session current session; unused
     * @return a new {@code CustomRegistrationProfile}
     */
    @Override
    public FormAction create(KeycloakSession session) {
        return new CustomRegistrationProfile();
    }

    /**
     * No server-level configuration. Partner checks are fixed in code.
     *
     * @param config Keycloak config scope; unused
     */
    @Override
    public void init(org.keycloak.Config.Scope config) {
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
     * Nothing to release. The email pattern is a static constant.
     */
    @Override
    public void close() {
    }

    /**
     * SPI id shown in the provider list and stored on the authentication execution.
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
     * @return {@code PMS Profile Validation}
     */
    @Override
    public String getDisplayType() {
        return "PMS Profile Validation";
    }

    /**
     * No reference category. The admin console groups this action with the
     * other registration form actions.
     *
     * @return always {@code null}
     */
    @Override
    public String getReferenceCategory() {
        return null;
    }

    /**
     * Marks the provider configurable so the admin console can attach an
     * execution config. {@link #getConfigProperties()} returns no properties;
     * the checks do not read that config.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isConfigurable() {
        return true;
    }

    /**
     * Requirements offered when this execution is added to a registration flow.
     *
     * @return {@link #REQUIREMENT_CHOICES}
     */
    @Override
    public Requirement[] getRequirementChoices() {
        return REQUIREMENT_CHOICES;
    }

    /**
     * Allows the admin console to treat the action as user-setup capable.
     * This implementation does not add a required action of its own.
     *
     * @return always {@code true}
     */
    @Override
    public boolean isUserSetupAllowed() {
        return true;
    }

    /**
     * Help text stored by the old provider and shown in the admin console.
     * The checks in {@link #validate(ValidationContext)} also cover partner
     * attributes and username spaces.
     *
     * @return the admin-console help string
     */
    @Override
    public String getHelpText() {
        return "Validates email, first name, and last name attributes and stores them in user data.";
    }

    /**
     * No admin-console config properties. Site and secret keys are not used here.
     *
     * @return always {@code null}
     */
    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return null;
    }
}
