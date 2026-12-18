package com.oneqms.storage.internal;

import com.oneqms.shared.QmsException;
import com.oneqms.storage.spi.BlobStoragePort;
import java.io.InputStream;
import java.net.URI;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;

/**
 * Standard S3-only storage adapter (DR-008).
 * Compatible with SeaweedFS (Apache 2.0), RustFS, Silo, licensed MinIO AIStor, Ceph RGW, AWS S3, GCS, R2.
 * Uses strictly standard S3 operations with zero vendor-specific extensions.
 */
@Component
@ConditionalOnProperty(name = "qms.storage.provider", havingValue = "S3_COMPATIBLE")
public class S3CompatibleStorageAdapter implements BlobStoragePort {

    private final S3Client s3Client;
    private final S3Presigner presigner;
    private final String bucket;

    public S3CompatibleStorageAdapter(
        @Value("${qms.storage.s3.endpoint}") String endpoint,
        @Value("${qms.storage.s3.bucket}") String bucket,
        @Value("${qms.storage.s3.region:us-east-1}") String region,
        @Value("${qms.storage.s3.access-key:}") String accessKey,
        @Value("${qms.storage.s3.secret-key:}") String secretKey
    ) {
        this.bucket = bucket;
        var creds = StaticCredentialsProvider.create(AwsBasicCredentials.create(accessKey, secretKey));
        var s3Config = S3Configuration.builder().pathStyleAccessEnabled(true).build();
        this.s3Client = S3Client.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.of(region))
            .credentialsProvider(creds)
            .serviceConfiguration(s3Config)
            .build();
        this.presigner = S3Presigner.builder()
            .endpointOverride(URI.create(endpoint))
            .region(Region.of(region))
            .credentialsProvider(creds)
            .serviceConfiguration(s3Config)
            .build();
    }

    @Override
    public void putObject(String relativeKey, InputStream data, long contentLength, String contentType) {
        validateRelativeKey(relativeKey);
        PutObjectRequest req = PutObjectRequest.builder()
            .bucket(bucket)
            .key(relativeKey)
            .contentType(contentType)
            .build();
        s3Client.putObject(req, RequestBody.fromInputStream(data, contentLength));
    }

    @Override
    public InputStream getObject(String relativeKey) {
        validateRelativeKey(relativeKey);
        try {
            return s3Client.getObject(GetObjectRequest.builder().bucket(bucket).key(relativeKey).build());
        } catch (NoSuchKeyException e) {
            throw QmsException.notFound("STORAGE_OBJECT_NOT_FOUND", "Object not found: " + relativeKey);
        }
    }

    @Override
    public boolean exists(String relativeKey) {
        validateRelativeKey(relativeKey);
        try {
            s3Client.headObject(HeadObjectRequest.builder().bucket(bucket).key(relativeKey).build());
            return true;
        } catch (NoSuchKeyException e) {
            return false;
        }
    }

    @Override
    public void deleteObject(String relativeKey) {
        validateRelativeKey(relativeKey);
        s3Client.deleteObject(DeleteObjectRequest.builder().bucket(bucket).key(relativeKey).build());
    }

    @Override
    public String createPresignedGetUrl(String relativeKey, Duration ttl) {
        validateRelativeKey(relativeKey);
        GetObjectPresignRequest presignReq = GetObjectPresignRequest.builder()
            .signatureDuration(ttl)
            .getObjectRequest(GetObjectRequest.builder().bucket(bucket).key(relativeKey).build())
            .build();
        return presigner.presignGetObject(presignReq).url().toString();
    }

    private void validateRelativeKey(String key) {
        if (key == null || key.isBlank() || key.startsWith("/") || key.contains("..")) {
            throw QmsException.badRequest("INVALID_OBJECT_KEY", "Object key must be a safe relative path");
        }
    }
}
