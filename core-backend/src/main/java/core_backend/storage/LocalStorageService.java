package core_backend.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

/** Keeps files in one directory on the local disk. */
@Service
public class LocalStorageService implements StorageService {

    private final Path root;

    public LocalStorageService(@Value("${app.storage.root}") String root) {
        this.root = Path.of(root).toAbsolutePath().normalize();
    }

    @Override
    public String store(byte[] content, String extension) {
        Path target = root.resolve(UUID.randomUUID() + "." + extension);
        try {
            Files.createDirectories(root);
            Files.write(target, content, StandardOpenOption.CREATE_NEW);
        } catch (IOException e) {
            throw new StorageException("Could not store file", e);
        }
        return target.toString();
    }

    @Override
    public void delete(String location) {
        Path target = Path.of(location).toAbsolutePath().normalize();
        if (!target.startsWith(root)) {
            throw new StorageException("Location is outside the storage root");
        }
        try {
            Files.deleteIfExists(target);
        } catch (IOException e) {
            throw new StorageException("Could not delete file", e);
        }
    }
}
