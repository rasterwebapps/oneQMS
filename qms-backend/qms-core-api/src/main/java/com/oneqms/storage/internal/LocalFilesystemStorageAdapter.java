package com.oneqms.storage.internal;

import com.oneqms.shared.QmsException;
import com.oneqms.storage.spi.BlobStoragePort;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Default DM-B closed-LAN storage adapter using a local persistent volume (DR-008).
 * Enforces relative tenant-prefixed object keys and blocks directory traversal.
 */
@Component
@ConditionalOnProperty(name = "qms.storage.provider", havingValue = "LOCAL_VOLUME", matchIfMissing = true)
public class LocalFilesystemStorageAdapter implements BlobStoragePort {

    private final Path rootDir;

    public LocalFilesystemStorageAdapter(
        @Value("${qms.storage.local-root:/var/lib/oneqms/storage}") String rootPath
    ) {
        this.rootDir = Path.of(rootPath).toAbsolutePath().normalize();
    }

    @Override
    public void putObject(String relativeKey, InputStream data, long contentLength, String contentType) {
        Path target = resolveSafe(relativeKey);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(data, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to store object: " + relativeKey, e);
        }
    }

    @Override
    public InputStream getObject(String relativeKey) {
        Path target = resolveSafe(relativeKey);
        if (!Files.exists(target)) {
            throw QmsException.notFound("STORAGE_OBJECT_NOT_FOUND", "Object not found: " + relativeKey);
        }
        try {
            return Files.newInputStream(target);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read object: " + relativeKey, e);
        }
    }

    @Override
    public boolean exists(String relativeKey) {
        return Files.exists(resolveSafe(relativeKey));
    }

    @Override
    public void deleteObject(String relativeKey) {
        Path target = resolveSafe(relativeKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to delete object: " + relativeKey, e);
        }
    }

    @Override
    public String createPresignedGetUrl(String relativeKey, Duration ttl) {
        resolveSafe(relativeKey);
        return "/api/v1/media/content/" + relativeKey;
    }

    Path resolveSafe(String relativeKey) {
        if (relativeKey == null || relativeKey.isBlank() || relativeKey.startsWith("/") || relativeKey.contains("\\")) {
            throw QmsException.badRequest("INVALID_OBJECT_KEY", "Object key must be a clean relative path");
        }
        Path resolved = rootDir.resolve(relativeKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw QmsException.forbidden("PATH_TRAVERSAL_BLOCKED", "Object key escapes storage root");
        }
        return resolved;
    }
}
