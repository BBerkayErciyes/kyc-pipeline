package core_backend.service;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.entity.User;
import core_backend.outbox.OutboxEvent;
import core_backend.outbox.OutboxEventRepository;
import core_backend.repository.KycDocumentRepository;
import core_backend.repository.UserRepository;
import core_backend.storage.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class KycDocumentService {

    private final KycDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final OutboxEventRepository outbox;
    private final UploadValidator uploadValidator;
    private final StorageService storageService;
    private final TransactionTemplate transaction;
    private final JsonMapper jsonMapper;

    public KycDocument uploadDocument(MultipartFile file, String userEmail) throws IOException {
        User user = findUser(userEmail);
        byte[] content = file.getBytes();
        ImageType type = uploadValidator.validate(content);

        String location = storageService.store(content, type.getExtension());
        try {
            KycDocument document = transaction.execute(status -> saveWithEvent(user, location));
            log.info("Document {} accepted", document.getId());
            return document;
        } catch (RuntimeException e) {
            storageService.delete(location);
            throw e;
        }
    }

    public List<KycDocument> getUserDocuments(String userEmail) {
        return documentRepository.findByUserId(findUser(userEmail).getId());
    }

    private KycDocument saveWithEvent(User user, String location) {
        KycDocument document = documentRepository.save(KycDocument.builder()
                .user(user)
                .filePath(location)
                .status(DocumentStatus.PENDING)
                .build());
        String payload = jsonMapper.writeValueAsString(Map.of(
                "documentId", document.getId().toString(),
                "filePath", location));
        outbox.save(new OutboxEvent(UUID.randomUUID(), document.getId(), "DocumentOcrRequested", payload));
        return document;
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
