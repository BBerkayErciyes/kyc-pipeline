package core_backend.storage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalStorageServiceTest {

    @TempDir
    Path temp;
    private LocalStorageService storage;

    @BeforeEach
    void setUp() {
        storage = new LocalStorageService(temp.resolve("root").toString());
    }

    @Test
    void storesUnderUuidNameAndDeletes() throws Exception {
        Path stored = Path.of(storage.store(new byte[]{1, 2}, "png"));

        assertThat(stored.getFileName().toString()).matches("[0-9a-f-]{36}\\.png");
        assertThat(Files.readAllBytes(stored)).containsExactly(1, 2);

        storage.delete(stored.toString());
        assertThat(stored).doesNotExist();
    }

    @Test
    void refusesToDeleteOutsideRoot() throws Exception {
        Path outside = Files.createFile(temp.resolve("outside.txt"));

        assertThatThrownBy(() -> storage.delete(outside.toString())).isInstanceOf(StorageException.class);
        assertThat(outside).exists();
    }
}
