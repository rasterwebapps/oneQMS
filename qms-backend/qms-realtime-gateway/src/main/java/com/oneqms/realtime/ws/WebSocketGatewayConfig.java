package com.oneqms.realtime.ws;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Registers the live /ws/v1 RFC 6455 endpoint and wires Valkey Pub/Sub fan-out
 * for tenant:* channels and qms:revocations (AC-13 <= 10s revocation teardown).
 */
@Configuration
@EnableWebSocket
public class WebSocketGatewayConfig implements WebSocketConfigurer {

    private static final Logger log = LoggerFactory.getLogger(WebSocketGatewayConfig.class);
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final QmsWebSocketHandler webSocketHandler;
    private final String[] allowedOriginPatterns;

    public WebSocketGatewayConfig(
        QmsWebSocketHandler webSocketHandler,
        @Value("${qms.ws.allowed-origin-patterns:https://*,http://localhost:*,http://127.0.0.1:*}") String originsCsv
    ) {
        this.webSocketHandler = webSocketHandler;
        this.allowedOriginPatterns = Arrays.stream(originsCsv.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toArray(String[]::new);
    }

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(webSocketHandler, "/ws/v1")
            .setAllowedOriginPatterns(allowedOriginPatterns.length > 0 ? allowedOriginPatterns : new String[]{"http://localhost:*"});
    }

    @Bean
    @ConditionalOnBean(RedisConnectionFactory.class)
    public RedisMessageListenerContainer valkeyPubSubContainer(RedisConnectionFactory connectionFactory) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);

        MessageListener tenantEventListener = (message, pattern) -> {
            String channel = new String(message.getChannel(), StandardCharsets.UTF_8);
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            dispatchOutboxMessage(channel, body);
        };

        MessageListener revocationListener = (message, pattern) -> {
            String body = new String(message.getBody(), StandardCharsets.UTF_8);
            // Format: CLIENT_REVOKED:{tenantId}:{clientId} or DEVICE_REVOKED:{tenantId}:{deviceId}
            String[] parts = body.split(":", 3);
            if (parts.length == 3) {
                try {
                    webSocketHandler.revokeClientSessions(Long.parseLong(parts[1]), parts[2]);
                } catch (NumberFormatException ex) {
                    log.warn("Ignoring malformed revocation message: {}", body);
                }
            }
        };

        container.addMessageListener(tenantEventListener, new PatternTopic("tenant:*"));
        container.addMessageListener(revocationListener, new ChannelTopic("qms:revocations"));
        return container;
    }

    /**
     * Parses structured OutboxRelayService JSON so both qms.v1 and qms.v1.compact (<512B SoC)
     * preserve real eventType and payload fields (tokenNumber, servicePointCode, overrideLanguage, etc.).
     */
    @SuppressWarnings("unchecked")
    void dispatchOutboxMessage(String channel, String body) {
        String eventType = "TOKEN_UPDATED";
        Map<String, Object> payload = new LinkedHashMap<>();
        try {
            Map<String, Object> parsed = MAPPER.readValue(body, MAP_TYPE);
            Object rawType = parsed.get("eventType");
            if (rawType instanceof String s && !s.isBlank()) {
                eventType = s;
            }
            Object rawPayload = parsed.get("payload");
            if (rawPayload instanceof Map<?, ?> nested) {
                for (Map.Entry<?, ?> entry : nested.entrySet()) {
                    if (entry.getKey() != null) {
                        payload.put(String.valueOf(entry.getKey()), entry.getValue());
                    }
                }
            } else {
                payload.putAll(parsed);
            }
        } catch (Exception ex) {
            log.warn("Failed to parse Valkey pub/sub payload on channel={}: {}", channel, ex.getMessage());
            payload.put("raw", body);
        }
        webSocketHandler.broadcastToChannel(channel, eventType, payload);
    }
}
