package info.mosip.keycloak.provider;

import org.keycloak.models.ClientSessionContext;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.ProtocolMapperModel;
import org.keycloak.models.UserSessionModel;
import org.keycloak.protocol.oidc.mappers.AbstractOIDCProtocolMapper;
import org.keycloak.protocol.oidc.mappers.OIDCAccessTokenMapper;
import org.keycloak.protocol.oidc.mappers.OIDCIDTokenMapper;
import org.keycloak.protocol.oidc.mappers.UserInfoTokenMapper;
import org.keycloak.provider.ProviderConfigProperty;
import org.keycloak.representations.IDToken;

import java.util.Collections;
import java.util.List;

/**
 * OIDC protocol mapper that writes the user-session id into {@code session_state}.
 *
 * <p>Provider id {@link #PROVIDER_ID} ({@code oidc-session-state-mapper}).
 * Keycloak 16 put {@code session_state} on tokens itself. Keycloak 26 does not.
 * MOSIP clients (and logout) still read that claim from the access token, the
 * ID token, and userinfo, so init and {@code migrate.py} create a client scope
 * named {@code session_state} and attach this mapper on Keycloak 17+.
 *
 * <p>Implements {@link OIDCAccessTokenMapper}, {@link OIDCIDTokenMapper}, and
 * {@link UserInfoTokenMapper} so the same claim is copied to all three
 * surfaces. The value is {@link UserSessionModel#getId()}. There is no
 * admin-console config; the claim name is fixed as {@link #CLAIM_SESSION_STATE}.
 *
 * <p>{@code client_credentials} tokens often have no user session; then
 * {@link #setClaim} skips the claim.
 */
public class SessionStateMapper extends AbstractOIDCProtocolMapper
        implements OIDCAccessTokenMapper, OIDCIDTokenMapper, UserInfoTokenMapper {

    /**
     * SPI id in {@code META-INF/services/org.keycloak.protocol.ProtocolMapper}.
     * Init looks up the mapper by this id when it builds the
     * {@code session_state} client scope. Do not rename.
     */
    public static final String PROVIDER_ID = "oidc-session-state-mapper";

    /**
     * Token claim name expected by MOSIP modules and by Keycloak 16 clients.
     */
    public static final String CLAIM_SESSION_STATE = "session_state";

    /**
     * Keycloak constructs the mapper through the protocol-mapper SPI. No
     * instance fields.
     */
    public SessionStateMapper() {
    }

    /**
     * Sets {@link #CLAIM_SESSION_STATE} to the current user-session id.
     *
     * <p>Does nothing when {@code userSession} is {@code null} (tokens with no
     * browser or service-account user session). {@code mappingModel} is ignored;
     * the claim name is not configurable.
     *
     * @param token token being built (access token, ID token, or userinfo)
     * @param mappingModel mapper row from the client scope; unused
     * @param userSession session whose id becomes the claim, or {@code null}
     * @param keycloakSession current Keycloak session; unused
     * @param clientSessionCtx client session context; unused
     */
    @Override
    protected void setClaim(IDToken token, ProtocolMapperModel mappingModel, UserSessionModel userSession,
                            KeycloakSession keycloakSession, ClientSessionContext clientSessionCtx) {
        if (userSession != null) {
            token.setOtherClaims(CLAIM_SESSION_STATE, userSession.getId());
        }
    }

    /**
     * SPI id stored on the protocol mapper model.
     *
     * @return {@link #PROVIDER_ID}
     */
    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    /**
     * Label in the admin console mapper picker.
     *
     * @return {@code Session State}
     */
    @Override
    public String getDisplayType() {
        return "Session State";
    }

    /**
     * Admin-console mapper category. {@link #TOKEN_MAPPER_CATEGORY} is inherited
     * from {@link AbstractOIDCProtocolMapper}.
     *
     * @return {@link #TOKEN_MAPPER_CATEGORY}
     */
    @Override
    public String getDisplayCategory() {
        return TOKEN_MAPPER_CATEGORY;
    }

    /**
     * Help text next to the mapper in the admin console.
     *
     * @return a short description of the {@code session_state} claim
     */
    @Override
    public String getHelpText() {
        return "Adds session_state from the user session id.";
    }

    /**
     * Configurable mapper properties. Empty because the claim name and value
     * are fixed in {@link #setClaim}.
     *
     * @return an empty list, never {@code null}
     */
    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return Collections.emptyList();
    }
}
