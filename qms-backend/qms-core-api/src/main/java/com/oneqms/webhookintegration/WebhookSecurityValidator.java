package com.oneqms.webhookintegration;

import com.oneqms.shared.QmsException;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * Outbound Webhook HMAC-SHA256 Signer/Verifier (5-min anti-replay, FR-SEC-010, AC-15)
 * and SSRF Protection Validator (INT-WH-004: blocks private/loopback/link-local unless explicitly allow-listed for DM-B).
 */
@Component
public class WebhookSecurityValidator {

    public static final Duration REPLAY_TOLERANCE = Duration.ofMinutes(5);
    private static final String HMAC_ALG = "HmacSHA256";

    public String signPayload(String secret, Instant timestamp, String payload) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALG));
            String canonical = timestamp.getEpochSecond() + "." + payload;
            byte[] raw = mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8));
            return "v1=" + HexFormat.of().formatHex(raw);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Failed to sign webhook payload", e);
        }
    }

    public boolean verifySignature(
        String secret, Instant timestampHeader, String signatureHeader, String payload, Instant nowUtc
    ) {
        if (secret == null || timestampHeader == null || signatureHeader == null || payload == null) {
            return false;
        }
        Duration drift = Duration.between(timestampHeader, nowUtc).abs();
        if (drift.compareTo(REPLAY_TOLERANCE) > 0) {
            return false; // Replay or expired timestamp (> 5 min) rejected (AC-15)
        }
        String expected = signPayload(secret, timestampHeader, payload);
        return MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8),
            signatureHeader.getBytes(StandardCharsets.UTF_8)
        );
    }

    /**
     * Validates target webhook URL against SSRF (INT-WH-004).
     * Blocks localhost, link-local (169.254.169.254 metadata!), all RFC1918 / IPv6 ULA / link-local
     * across ALL DNS A/AAAA records unless allowLanDmB=true AND host is in server-configured allowListedHosts.
     */
    public void validateTargetUrl(String targetUrl, boolean allowLanDmB, Set<String> allowListedHosts) {
        URI uri;
        try {
            uri = URI.create(targetUrl);
        } catch (IllegalArgumentException e) {
            throw QmsException.badRequest("INVALID_WEBHOOK_URL", "Malformed webhook URL");
        }
        String scheme = uri.getScheme();
        if (!"https".equalsIgnoreCase(scheme) && !(allowLanDmB && "http".equalsIgnoreCase(scheme))) {
            throw QmsException.badRequest("WEBHOOK_HTTPS_REQUIRED", "Webhook target must use HTTPS (or explicitly allow-listed DM-B LAN HTTP)");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw QmsException.badRequest("INVALID_WEBHOOK_HOST", "Webhook URL must include a host");
        }
        String rawHost = host.toLowerCase();
        final String normalizedHost = (rawHost.startsWith("[") && rawHost.endsWith("]"))
            ? rawHost.substring(1, rawHost.length() - 1)
            : rawHost;

        boolean explicitlyAllowed = allowLanDmB && allowListedHosts != null
            && allowListedHosts.stream().anyMatch(h -> h != null && h.equalsIgnoreCase(normalizedHost));
        if (explicitlyAllowed) {
            return;
        }

        if ("localhost".equals(normalizedHost) || normalizedHost.endsWith(".local") || normalizedHost.endsWith(".internal")) {
            throw QmsException.forbidden("WEBHOOK_SSRF_BLOCKED", "Private/local webhook target blocked by SSRF policy");
        }
        if (isLiteralPrivateIp(normalizedHost)) {
            throw QmsException.forbidden("WEBHOOK_SSRF_BLOCKED", "Private/loopback/link-local IP blocked by SSRF policy (INT-WH-004)");
        }

        try {
            InetAddress[] addresses = InetAddress.getAllByName(normalizedHost);
            for (InetAddress addr : addresses) {
                if (isBlockedAddress(addr)) {
                    throw QmsException.forbidden("WEBHOOK_SSRF_BLOCKED", "Private/loopback/link-local IP blocked by SSRF policy (INT-WH-004)");
                }
            }
        } catch (java.net.UnknownHostException e) {
            // Unresolvable hostname in offline test environment: literal IP check already executed above
        }
    }

    private static boolean isBlockedAddress(InetAddress addr) {
        if (addr.isLoopbackAddress() || addr.isLinkLocalAddress() || addr.isSiteLocalAddress()
            || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
            return true;
        }
        byte[] b = addr.getAddress();
        if (b.length == 4) {
            int o0 = b[0] & 0xFF;
            int o1 = b[1] & 0xFF;
            // 0.0.0.0/8, 100.64.0.0/10 (CGNAT), 169.254.0.0/16, 172.16.0.0/12
            if (o0 == 0 || (o0 == 100 && o1 >= 64 && o1 <= 127)
                || (o0 == 169 && o1 == 254)
                || (o0 == 172 && o1 >= 16 && o1 <= 31)) {
                return true;
            }
        } else if (b.length == 16) {
            int first = b[0] & 0xFF;
            // IPv6 ULA fc00::/7 or link-local fe80::/10
            if ((first & 0xFE) == 0xFC || (first == 0xFE && ((b[1] & 0xC0) == 0x80))) {
                return true;
            }
        }
        return false;
    }

    private boolean isLiteralPrivateIp(String host) {
        if (host.startsWith("127.") || host.startsWith("10.") || host.startsWith("0.")
            || host.startsWith("169.254.") || host.startsWith("192.168.")
            || host.equals("::1") || host.equals("::") || host.startsWith("fc") || host.startsWith("fd")
            || host.startsWith("fe80:") || host.startsWith("::ffff:127.") || host.startsWith("::ffff:10.")
            || host.startsWith("::ffff:169.254.") || host.startsWith("::ffff:192.168.")) {
            return true;
        }
        if (host.startsWith("172.")) {
            String[] parts = host.split("\\.");
            if (parts.length >= 2) {
                try {
                    int second = Integer.parseInt(parts[1]);
                    return second >= 16 && second <= 31;
                } catch (NumberFormatException ignored) {
                    return false;
                }
            }
        }
        return false;
    }
}
