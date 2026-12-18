package com.oneqms.webhookintegration.web;

import com.oneqms.shared.TenantContext;
import com.oneqms.webhookintegration.WebhookSubscriptionService;
import com.oneqms.webhookintegration.WebhookSubscriptionService.DlqDeliveryView;
import com.oneqms.webhookintegration.WebhookSubscriptionService.SubscriptionView;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Outbound Webhook Subscription Registry API (INT-WH-001..004).
 * SSRF DM-B LAN allow-lists are sourced strictly from server configuration — never client request bodies.
 */
@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {

    private final WebhookSubscriptionService webhookService;
    private final boolean allowLanDmB;
    private final Set<String> allowedLanHosts;

    public WebhookController(WebhookSubscriptionService webhookService) {
        this(webhookService, false, "");
    }

    @Autowired
    public WebhookController(
        WebhookSubscriptionService webhookService,
        @Value("${qms.webhooks.allow-lan-dm-b:false}") boolean allowLanDmB,
        @Value("${qms.webhooks.allowed-lan-hosts:}") String allowedLanHostsCsv
    ) {
        this.webhookService = webhookService;
        this.allowLanDmB = allowLanDmB;
        this.allowedLanHosts = Arrays.stream(allowedLanHostsCsv.split(","))
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .collect(Collectors.toUnmodifiableSet());
    }

    public record CreateWebhookRequest(
        @NotBlank String targetUrl,
        @NotEmpty Set<String> eventTypes,
        @NotBlank String signingSecret
    ) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN') or hasAuthority('SCOPE_config:admin')")
    public SubscriptionView create(@Valid @RequestBody CreateWebhookRequest req) {
        return webhookService.createSubscription(
            TenantContext.requireTenantId(),
            req.targetUrl(),
            req.eventTypes(),
            req.signingSecret(),
            allowLanDmB,
            allowedLanHosts
        );
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','AUDITOR') or hasAuthority('SCOPE_config:admin')")
    public List<SubscriptionView> list() {
        return webhookService.listByTenant(TenantContext.requireTenantId());
    }

    @GetMapping("/deliveries/dlq")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','AUDITOR') or hasAuthority('SCOPE_config:admin')")
    public List<DlqDeliveryView> listDlq() {
        return webhookService.listDlqDeliveries(TenantContext.requireTenantId());
    }

    @PostMapping("/deliveries/{deliveryId}/replay")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER') or hasAuthority('SCOPE_config:admin')")
    public Map<String, Object> replayDlq(@PathVariable long deliveryId) {
        return webhookService.replayDlqDelivery(TenantContext.requireTenantId(), deliveryId);
    }
}
