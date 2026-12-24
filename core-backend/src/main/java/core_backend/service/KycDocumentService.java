package core_backend.service;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.entity.User;
import core_backend.messaging.DocumentOcrRequested;
import core_backend.outbox.Outbox;
import core_backend.repository.KycDocumentRepository;
import core_backend.repository.UserRepository;
import core_backend.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class KycDocumentService {

    private final KycDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final Outbox outbox;
    private final UploadValidator uploadValidator;
    private final StorageService storageService;
    private final TransactionTemplate transaction;

    public KycDocument uploadDocument(MultipartFile file, String userEmail) throws IOException {
        User user = findUser(userEmail);
        byte[] content = file.getBytes();
        ImageType type = uploadValidator.validate(content);

        String storageKey = storageService.store(content, type.getExtension());
        UUID correlationId = UUID.randomUUID();
        try (var ignored = MDC.putCloseable("correlationId", correlationId.toString())) {
            KycDocument document = transaction.execute(status -> saveWithEvent(user, storageKey, correlationId));
            log.info("Document {} accepted", document.getId());
            return document;
        } catch (RuntimeException e) {
            storageService.delete(storageKey);
            throw e;
        }
    }

    public List<KycDocument> getUserDocuments(String userEmail) {
        return documentRepository.findByUserId(findUser(userEmail).getId());
    }

    private KycDocument saveWithEvent(User user, String storageKey, UUID correlationId) {
        KycDocument document = documentRepository.save(KycDocument.builder()
                .user(user)
                .storageKey(storageKey)
                .status(DocumentStatus.PENDING)
                .build());
        // A document is its own case until cases exist.
        outbox.add(document.getId(), correlationId,
                new DocumentOcrRequested(document.getId(), storageKey, DocumentOcrRequested.ID_CARD));
        return document;
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
