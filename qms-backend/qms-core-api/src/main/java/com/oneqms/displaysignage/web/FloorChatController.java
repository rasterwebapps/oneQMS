package com.oneqms.displaysignage.web;

import com.oneqms.displaysignage.FloorChatService;
import com.oneqms.displaysignage.FloorChatService.ChatMessageView;
import com.oneqms.shared.TenantContext;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Operator–Manager Floor Chat REST API (FR-OPR-010, V010 chat_messages).
 */
@RestController
@RequestMapping("/api/v1/sites/{siteId}/chat")
public class FloorChatController {

    private final FloorChatService chatService;

    public FloorChatController(FloorChatService chatService) {
        this.chatService = chatService;
    }

    public record PostChatRequest(
        String roomId,
        @NotBlank String body
    ) {}

    @GetMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR')")
    public List<ChatMessageView> list(
        @PathVariable UUID siteId,
        @RequestParam(defaultValue = "floor-general") String roomId,
        @RequestParam(defaultValue = "50") int limit
    ) {
        return chatService.listMessages(TenantContext.requireTenantId(), siteId, roomId, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR')")
    public ChatMessageView post(
        @PathVariable UUID siteId,
        @Valid @RequestBody PostChatRequest req,
        org.springframework.security.core.Authentication auth
    ) {
        TenantContext.Context ctx = TenantContext.get().orElseThrow();
        String role = auth == null ? "OPERATOR" : auth.getAuthorities().stream()
            .map(a -> a.getAuthority())
            .filter(a -> a.startsWith("ROLE_"))
            .map(a -> a.substring("ROLE_".length()))
            .findFirst()
            .orElse("OPERATOR");
        return chatService.postMessage(
            TenantContext.requireTenantId(), siteId, req.roomId(), ctx.actorId(), role, req.body()
        );
    }
}
