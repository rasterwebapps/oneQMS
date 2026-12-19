package com.oneqms.storage.web;

import com.oneqms.shared.QmsException;
import com.oneqms.shared.TenantContext;
import com.oneqms.storage.spi.BlobStoragePort;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.time.Duration;

/**
 * Authenticated Media & Audio Clip Streaming Endpoint backing LocalFilesystemStorageAdapter (DR-008, AC-10).
 * Strictly verifies that requested object keys start with `tenant:{tenantId}/` or `tenants/{tenantId}/`.
 */
@RestController
@RequestMapping("/api/v1/media")
public class StorageMediaController {

    private static final String PREFIX = "/api/v1/media/content/";

    private final BlobStoragePort blobStorage;

    public StorageMediaController(BlobStoragePort blobStorage) {
        this.blobStorage = blobStorage;
    }

    @GetMapping("/content/**")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN','SITE_MANAGER','OPERATOR','DEVICE','API_CLIENT') or hasAuthority('SCOPE_display:subscribe') or hasAuthority('SCOPE_token:read')")
    public ResponseEntity<byte[]> downloadContent(HttpServletRequest request) {
        long tenantId = TenantContext.requireTenantId();
        String uri = request.getRequestURI();
        int idx = uri.indexOf(PREFIX);
        if (idx < 0) {
            throw QmsException.badRequest("INVALID_MEDIA_KEY", "Missing media object key");
        }
        String key = uri.substring(idx + PREFIX.length());
        if (key.isBlank() || key.contains("..") || key.startsWith("/")) {
            throw QmsException.badRequest("INVALID_MEDIA_KEY", "Invalid relative media key");
        }
        boolean ownedByTenant = key.startsWith("tenant:" + tenantId + "/")
            || key.startsWith("tenants/" + tenantId + "/");
        if (!ownedByTenant) {
            throw QmsException.forbidden("CROSS_TENANT_MEDIA_DENIED", "Access denied to another tenant's media object");
        }
        byte[] content;
        try (var stream = blobStorage.getObject(key)) {
            content = stream.readAllBytes();
        } catch (java.io.IOException e) {
            throw QmsException.notFound("MEDIA_NOT_FOUND", "Media object could not be read");
        }
        MediaType mediaType = resolveMediaType(key);
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
            .contentType(mediaType)
            .body(content);
    }

    private static MediaType resolveMediaType(String key) {
        String lower = key.toLowerCase();
        if (lower.endsWith(".wav")) {
            return MediaType.parseMediaType("audio/wav");
        }
        if (lower.endsWith(".mp3")) {
            return MediaType.parseMediaType("audio/mpeg");
        }
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".mp4")) {
            return MediaType.parseMediaType("video/mp4");
        }
        return MediaType.APPLICATION_OCTET_STREAM;
    }
}
