package com.oneqms.notification.internal;

import com.oneqms.notification.spi.NotificationPort;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Phase 4 Visitor WhatsApp Business template adapter behind NotificationPort SPI (DEC-14).
 */
@Component
public class WhatsAppNotificationAdapter implements NotificationPort {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppNotificationAdapter.class);

    @Override
    public void send(String channel, String recipient, String templateCode, Map<String, Object> variables) {
        if (!supportsChannel(channel)) {
            throw new IllegalArgumentException("Unsupported channel for WhatsApp adapter: " + channel);
        }
        if (templateCode == null || templateCode.isBlank()) {
            throw new IllegalArgumentException("WhatsApp requires a pre-approved templateCode");
        }
        log.info(
            "WHATSAPP_TEMPLATE dispatched template={} recipient={} locale={}",
            templateCode,
            SmsDltNotificationAdapter.maskPhone(recipient),
            variables.getOrDefault("locale", "en")
        );
    }

    @Override
    public boolean supportsChannel(String channel) {
        return "WHATSAPP".equalsIgnoreCase(channel);
    }
}
