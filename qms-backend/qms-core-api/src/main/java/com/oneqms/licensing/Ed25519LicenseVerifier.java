package com.oneqms.licensing;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.util.Base64;
import org.springframework.stereotype.Component;

/**
 * Pure-JDK 25 Ed25519 signature signer/verifier for offline DM-B license files (DEC-02, GAP-05).
 */
@Component
public class Ed25519LicenseVerifier {

    private static final String ALGORITHM = "Ed25519";

    public String sign(LicensePayload payload, PrivateKey privateKey) {
        try {
            Signature signer = Signature.getInstance(ALGORITHM);
            signer.initSign(privateKey);
            signer.update(payload.canonicalSigningString().getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signer.sign());
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign license payload", e);
        }
    }

    public boolean verify(LicensePayload payload, String base64Signature, PublicKey publicKey) {
        if (payload == null || base64Signature == null || base64Signature.isBlank() || publicKey == null) {
            return false;
        }
        try {
            byte[] sigBytes = Base64.getDecoder().decode(base64Signature);
            Signature verifier = Signature.getInstance(ALGORITHM);
            verifier.initVerify(publicKey);
            verifier.update(payload.canonicalSigningString().getBytes(StandardCharsets.UTF_8));
            return verifier.verify(sigBytes);
        } catch (IllegalArgumentException | GeneralSecurityException e) {
            return false;
        }
    }
}
