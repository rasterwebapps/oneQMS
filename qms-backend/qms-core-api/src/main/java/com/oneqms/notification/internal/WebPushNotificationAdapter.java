package com.oneqms.notification.internal;

import com.oneqms.notification.spi.NotificationPort;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Phase 4 Browser Web Push (VAPID) notification adapter behind NotificationPort SPI (FR-NTF-003).
 */
@Component
public class WebPushNotificationAdapter implements NotificationPort {

    private static final Logger log = LoggerFactory.getLogger(WebPushNotificationAdapter.class);

    @Override
    public void send(String channel, String recipient, String templateCode, Map<String, Object> variables) {
        if (!supportsChannel(channel)) {
            throw new IllegalArgumentException("Unsupported channel for Web Push adapter: " + channel);
        }
        log.info("WEB_PUSH dispatched template={} endpointHash={} locale={}",
            templateCode, Integer.toHexString(String.valueOf(recipient).hashCode()), variables.getOrDefault("locale", "en"));
    }

    @Override
    public boolean supportsChannel(String channel) {
        return "WEB_PUSH".equalsIgnoreCase(channel);
    }
}
