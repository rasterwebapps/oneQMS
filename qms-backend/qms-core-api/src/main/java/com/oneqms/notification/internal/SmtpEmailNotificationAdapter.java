package com.oneqms.notification.internal;

import com.oneqms.notification.spi.NotificationPort;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

/**
 * Release 1 Internal SMTP Email adapter for Manager/Admin operational alerts
 * (SLA breaches, thermal printer PAPER_OUT/JAM faults — DEC-14).
 * Dispatches real SMTP messages via JavaMailSender when configured, with safe log fallback.
 */
@Component
public class SmtpEmailNotificationAdapter implements NotificationPort {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailNotificationAdapter.class);

    private final JavaMailSender mailSender;
    private final String fromAddress;
    private final boolean smtpEnabled;

    public SmtpEmailNotificationAdapter() {
        this(null, "no-reply@oneqms.local", false);
    }

    @Autowired
    public SmtpEmailNotificationAdapter(
        @Autowired(required = false) JavaMailSender mailSender,
        @Value("${qms.mail.from:no-reply@oneqms.local}") String fromAddress,
        @Value("${qms.mail.smtp-enabled:false}") boolean smtpEnabled
    ) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
        this.smtpEnabled = smtpEnabled;
    }

    @Override
    public void send(String channel, String recipient, String templateCode, Map<String, Object> variables) {
        if (!supportsChannel(channel)) {
            throw new IllegalArgumentException("Unsupported channel for SMTP adapter: " + channel);
        }
        if (smtpEnabled && mailSender != null) {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(fromAddress);
            msg.setTo(recipient);
            msg.setSubject("[oneQMS Alert] " + templateCode);
            msg.setText("Operational alert " + templateCode + " details: " + variables);
            mailSender.send(msg);
        }
        // Safe operational log (no visitor PII; recipient is internal staff/manager email)
        log.info("SMTP_ALERT dispatched template={} recipient={} smtpLive={} keys={}",
            templateCode, recipient, smtpEnabled && mailSender != null, variables.keySet());
    }

    @Override
    public boolean supportsChannel(String channel) {
        return "EMAIL".equalsIgnoreCase(channel);
    }
}
