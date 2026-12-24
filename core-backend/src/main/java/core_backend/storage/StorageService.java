package core_backend.storage;

/** Stores uploaded files. Callers never choose the stored name. */
public interface StorageService {

    /**
     * Stores the content under a generated name.
     *
     * @param extension extension without a dot, derived from the detected file type
     * @return the location of the stored file
     */
    String store(byte[] content, String extension);

    /** Deletes a stored file. Does nothing if it no longer exists. */
    void delete(String location);
}
