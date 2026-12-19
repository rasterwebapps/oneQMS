package com.oneqms.notification.internal;

import com.oneqms.notification.spi.NotificationPort;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Phase 4 Visitor SMS / India TRAI DLT compliant adapter behind NotificationPort SPI (DEC-14).
 * Requires DLT entityId + templateId and masks visitor phone numbers in logs (DEC-13 zero PII logs).
 */
@Component
public class SmsDltNotificationAdapter implements NotificationPort {

    private static final Logger log = LoggerFactory.getLogger(SmsDltNotificationAdapter.class);

    @Override
    public void send(String channel, String recipient, String templateCode, Map<String, Object> variables) {
        if (!supportsChannel(channel)) {
            throw new IllegalArgumentException("Unsupported channel for SMS DLT adapter: " + channel);
        }
        String entityId = stringVal(variables.get("dltEntityId"));
        String dltTemplateId = stringVal(variables.get("dltTemplateId"));
        if (entityId.isBlank() || dltTemplateId.isBlank()) {
            throw new IllegalArgumentException(
                "SMS dispatch blocked: India DLT entityId and dltTemplateId are mandatory"
            );
        }
        log.info(
            "SMS_DLT dispatched template={} dltTemplateId={} recipient={} vars={}",
            templateCode,
            dltTemplateId,
            maskPhone(recipient),
            variables.keySet()
        );
    }

    @Override
    public boolean supportsChannel(String channel) {
        return "SMS".equalsIgnoreCase(channel);
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) {
            return "****";
        }
        return "******" + phone.substring(phone.length() - 4);
    }

    private static String stringVal(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }
}
