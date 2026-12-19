package com.oneqms.notification.spi;

import java.util.Map;

/**
 * Hexagonal SPI for multi-channel notifications (DEC-14).
 * Release 1 ships SmtpEmailAdapter for Manager/Admin operational alerts;
 * Phase 4 adds SMS (India DLT), WhatsApp Business, and Web Push adapters.
 */
public interface NotificationPort {

    void send(String channel, String recipient, String templateCode, Map<String, Object> variables);

    boolean supportsChannel(String channel);
}
