package com.oneqms.securityregistry;

import com.oneqms.shared.QmsException;
import java.util.Collection;
import java.util.Set;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

/**
 * Enforces MFA step-up verification on high-impact administrative mutations
 * such as Global Token Mode toggle, break-glass overrides, and high-risk scope approval (FR-SEC-017).
 */
@Component
public class MfaStepUpValidator {

    private static final Set<String> ACCEPTED_MFA_AMR = Set.of("mfa", "otp", "totp", "webauthn", "hwk");
    private static final Set<String> ACCEPTED_MFA_ACR = Set.of("aal2", "aal3", "urn:oneqms:mfa", "2");

    public void requireMfaStepUp(Jwt jwt, String operationName) {
        if (jwt == null || !hasStrongMfa(jwt)) {
            throw QmsException.forbidden(
                "MFA_STEP_UP_REQUIRED",
                "Operation '" + operationName + "' requires verified MFA step-up authentication (FR-SEC-017)"
            );
        }
    }

    public boolean hasStrongMfa(Jwt jwt) {
        if (jwt == null) {
            return false;
        }
        Object amrObj = jwt.getClaim("amr");
        if (amrObj instanceof Collection<?> amrs) {
            for (Object item : amrs) {
                if (item != null && ACCEPTED_MFA_AMR.contains(String.valueOf(item).toLowerCase())) {
                    return true;
                }
            }
        }
        String acr = jwt.getClaimAsString("acr");
        return acr != null && ACCEPTED_MFA_ACR.contains(acr.trim().toLowerCase());
    }
}
