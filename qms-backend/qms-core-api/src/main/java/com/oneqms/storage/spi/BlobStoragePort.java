package com.oneqms.storage.spi;

import java.io.InputStream;
import java.time.Duration;

/**
 * Hexagonal SPI for object/media storage (DR-008).
 * Implementations: LocalFilesystemStorageAdapter (DM-B default) and S3CompatibleStorageAdapter
 * (SeaweedFS Apache 2.0 / Cloud S3 — standard S3 API only, relative keys only).
 */
public interface BlobStoragePort {

    void putObject(String relativeKey, InputStream data, long contentLength, String contentType);

    InputStream getObject(String relativeKey);

    boolean exists(String relativeKey);

    void deleteObject(String relativeKey);

    String createPresignedGetUrl(String relativeKey, Duration ttl);
}
