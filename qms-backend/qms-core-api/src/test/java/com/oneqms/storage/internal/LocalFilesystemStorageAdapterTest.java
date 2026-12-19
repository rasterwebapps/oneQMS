package com.oneqms.storage.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.oneqms.shared.QmsException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LocalFilesystemStorageAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void putsReadsAndDeletesRelativeTenantObject() throws Exception {
        LocalFilesystemStorageAdapter adapter = new LocalFilesystemStorageAdapter(tempDir.toString());
        byte[] content = "audio-mp3-bytes".getBytes(StandardCharsets.UTF_8);
        String key = "tenants/1/audio/ta/G-042.mp3";

        adapter.putObject(key, new ByteArrayInputStream(content), content.length, "audio/mpeg");
        assertThat(adapter.exists(key)).isTrue();
        try (var in = adapter.getObject(key)) {
            assertThat(in.readAllBytes()).isEqualTo(content);
        }
        adapter.deleteObject(key);
        assertThat(adapter.exists(key)).isFalse();
    }

    @Test
    void blocksPathTraversalAttempts() {
        LocalFilesystemStorageAdapter adapter = new LocalFilesystemStorageAdapter(tempDir.toString());
        assertThatThrownBy(() -> adapter.exists("../../etc/passwd"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("PATH_TRAVERSAL_BLOCKED"));

        assertThatThrownBy(() -> adapter.exists("/etc/passwd"))
            .isInstanceOf(QmsException.class)
            .satisfies(ex -> assertThat(((QmsException) ex).getErrorCode()).isEqualTo("INVALID_OBJECT_KEY"));
    }
}
