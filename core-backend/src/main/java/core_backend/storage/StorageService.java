package core_backend.storage;

/** Stores uploaded files. Files are addressed by key, and callers never choose the key. */
public interface StorageService {

    /**
     * Stores the content under a generated key.
     *
     * @param extension extension without a dot, derived from the detected file type
     * @return the storage key
     */
    String store(byte[] content, String extension);

    byte[] load(String key);

    /** Deletes a stored file. Does nothing if it no longer exists. */
    void delete(String key);
}
