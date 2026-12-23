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
 * Writes the user-session id into the {@code session_state} claim.
 *
 * <p>Provider id {@code oidc-session-state-mapper}. Keycloak 26 stopped
 * emitting {@code session_state}. MOSIP clients still read that claim from
 * the access token, the ID token, and the userinfo response, so init creates
 * a client scope of the same name and assigns this mapper on Keycloak 17 and
 * later. The claim value is {@link UserSessionModel#getId()}.
 */
public class SessionStateMapper extends AbstractOIDCProtocolMapper
        implements OIDCAccessTokenMapper, OIDCIDTokenMapper, UserInfoTokenMapper {

    /**
     * SPI id registered in {@code META-INF/services/org.keycloak.protocol.ProtocolMapper}.
     * The init job looks up the mapper by this id when it builds the
     * {@code session_state} client scope.
     */
    public static final String PROVIDER_ID = "oidc-session-state-mapper";

    /**
     * Sets {@code session_state} to the current user-session id.
     *
     * <p>Skips the claim when {@code userSession} is null, which happens for
     * tokens that are not tied to a browser or service-account session.
     * The mapper model has no config; the claim name is fixed.
     *
     * @param token token being built (access token, ID token, or userinfo)
     * @param mappingModel mapper configuration from the client scope; unused
     * @param userSession session whose id becomes the claim value
     * @param keycloakSession current session; unused
     * @param clientSessionCtx client session context; unused
     */
    @Override
    protected void setClaim(IDToken token, ProtocolMapperModel mappingModel, UserSessionModel userSession,
                            KeycloakSession keycloakSession, ClientSessionContext clientSessionCtx) {
        if (userSession != null) {
            token.setOtherClaims("session_state", userSession.getId());
        }
    }

    /**
     * SPI id stored on the protocol mapper.
     *
     * @return {@link #PROVIDER_ID}
     */
    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    /**
     * Label in the admin console mapper list.
     *
     * @return {@code Session State}
     */
    @Override
    public String getDisplayType() {
        return "Session State";
    }

    /**
     * Category used by the admin console to group token mappers.
     *
     * @return {@link #TOKEN_MAPPER_CATEGORY}
     */
    @Override
    public String getDisplayCategory() {
        return TOKEN_MAPPER_CATEGORY;
    }

    /**
     * Help text shown next to the mapper in the admin console.
     *
     * @return a short description of the {@code session_state} claim
     */
    @Override
    public String getHelpText() {
        return "Adds session_state from the user session id.";
    }

    /**
     * No configurable properties. The claim name and value are fixed in
     * {@link #setClaim}.
     *
     * @return an empty list
     */
    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return Collections.emptyList();
    }
}
