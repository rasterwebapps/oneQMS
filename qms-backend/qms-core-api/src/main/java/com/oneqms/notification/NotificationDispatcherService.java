package com.oneqms.notification;

import com.oneqms.notification.spi.NotificationPort;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Channel-agnostic Notification Dispatcher routing EMAIL (R1), SMS/DLT (P4), and WHATSAPP (P4)
 * strictly through NotificationPort SPI implementations.
 */
@Service
public class NotificationDispatcherService {

    private final List<NotificationPort> ports;

    public NotificationDispatcherService(List<NotificationPort> ports) {
        this.ports = ports;
    }

    public String dispatch(String channel, String recipient, String templateCode, Map<String, Object> variables) {
        NotificationPort adapter = ports.stream()
            .filter(p -> p.supportsChannel(channel))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("No NotificationPort registered for channel: " + channel));
        adapter.send(channel, recipient, templateCode, variables);
        return adapter.getClass().getSimpleName();
    }
}
