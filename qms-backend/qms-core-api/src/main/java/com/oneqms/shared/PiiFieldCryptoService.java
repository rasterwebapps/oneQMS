package com.oneqms.shared;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Authenticated AES-256-GCM field-level encryption for optional visitor contact PII (DEC-13).
 * Wire format: [keyVersion:1B][iv:12B][ciphertext+16B GCM tag].
 * Tampering with any byte fails authentication with AEADBadTagException.
 */
@Component
public class PiiFieldCryptoService {

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final byte KEY_VERSION = 1;

    private static final String DEFAULT_DEV_SECRET = "dev-only-change-in-prod-32-byte-pii-aes-key";

    private final SecretKeySpec keySpec;
    private final SecureRandom secureRandom = new SecureRandom();

    public PiiFieldCryptoService(String masterSecret) {
        this(masterSecret, false);
    }

    @Autowired
    public PiiFieldCryptoService(
        @Value("${qms.privacy.pii-master-key:dev-only-change-in-prod-32-byte-pii-aes-key}") String masterSecret,
        @Value("${qms.privacy.fail-fast-on-dev-secrets:false}") boolean failFastOnDevSecrets
    ) {
        if (failFastOnDevSecrets && (masterSecret == null || masterSecret.isBlank() || DEFAULT_DEV_SECRET.equals(masterSecret) || masterSecret.length() < 32)) {
            throw new IllegalStateException("SECURITY VIOLATION: Set a strong 32+ byte QMS_PRIVACY_PII_MASTER_KEY in production");
        }
        this.keySpec = deriveAes256Key(masterSecret);
    }

    public byte[] encrypt(String plaintext) {
        if (plaintext == null || plaintext.isEmpty()) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));

            ByteBuffer buf = ByteBuffer.allocate(1 + IV_LENGTH + cipherText.length);
            buf.put(KEY_VERSION);
            buf.put(iv);
            buf.put(cipherText);
            return buf.array();
        } catch (Exception e) {
            throw new IllegalStateException("AES-256-GCM encryption failed", e);
        }
    }

    public String decrypt(byte[] encrypted) {
        if (encrypted == null || encrypted.length < 1 + IV_LENGTH + 16) {
            throw QmsException.badRequest("INVALID_ENCRYPTED_PII", "Malformed encrypted PII payload");
        }
        try {
            byte version = encrypted[0];
            if (version != KEY_VERSION) {
                throw QmsException.badRequest("UNSUPPORTED_KEY_VERSION", "Unsupported PII key version: " + version);
            }
            byte[] iv = Arrays.copyOfRange(encrypted, 1, 1 + IV_LENGTH);
            byte[] cipherText = Arrays.copyOfRange(encrypted, 1 + IV_LENGTH, encrypted.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (QmsException qmsEx) {
            throw qmsEx;
        } catch (Exception e) {
            throw QmsException.badRequest("PII_DECRYPTION_FAILED", "PII integrity check failed");
        }
    }

    private static SecretKeySpec deriveAes256Key(String secret) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256")
                .digest(secret.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(hash, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
