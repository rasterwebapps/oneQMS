package com.oneqms.notification;

import com.oneqms.shared.QmsException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Service;

/**
 * Per-recipient Notification Consent & Opt-Out Guard (FR-NTF-001..003, DEC-13 DPDP).
 * Blocks outbound SMS/WhatsApp/WebPush notifications if a visitor has opted out ("STOP").
 */
@Service
public class NotificationConsentService {

    private final Map<String, Boolean> optOutRegistry = new ConcurrentHashMap<>();

    public void recordOptOut(long tenantId, String channel, String recipient) {
        optOutRegistry.put(key(tenantId, channel, recipient), Boolean.TRUE);
    }

    public void recordOptIn(long tenantId, String channel, String recipient) {
        optOutRegistry.remove(key(tenantId, channel, recipient));
    }

    public boolean isOptedOut(long tenantId, String channel, String recipient) {
        return Boolean.TRUE.equals(optOutRegistry.get(key(tenantId, channel, recipient)));
    }

    public void requireConsent(long tenantId, String channel, String recipient) {
        if (isOptedOut(tenantId, channel, recipient)) {
            throw QmsException.forbidden(
                "NOTIFICATION_OPTED_OUT",
                "Recipient has opted out of " + channel + " notifications (DPDP/TRAI compliance)"
            );
        }
    }

    private static String key(long tenantId, String channel, String recipient) {
        return tenantId + ":" + channel.toUpperCase() + ":" + (recipient == null ? "" : recipient.trim());
    }
}
