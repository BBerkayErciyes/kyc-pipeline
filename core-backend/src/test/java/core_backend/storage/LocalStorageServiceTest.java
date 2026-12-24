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
    void storesUnderUuidKeyLoadsAndDeletes() {
        String key = storage.store(new byte[]{1, 2}, "png");

        assertThat(key).matches("[0-9a-f-]{36}\\.png");
        assertThat(storage.load(key)).containsExactly(1, 2);

        storage.delete(key);
        assertThat(temp.resolve("root").resolve(key)).doesNotExist();
    }

    @Test
    void refusesKeysOutsideRoot() throws Exception {
        Path outside = Files.createFile(temp.resolve("outside.txt"));

        for (String key : new String[]{outside.toString(), "../outside.txt", "a/../../outside.txt", ""}) {
            assertThatThrownBy(() -> storage.delete(key)).isInstanceOf(StorageException.class);
            assertThatThrownBy(() -> storage.load(key)).isInstanceOf(StorageException.class);
        }
        assertThat(outside).exists();
    }
}
