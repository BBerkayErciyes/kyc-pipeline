package core_backend.service;

import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.entity.User;
import core_backend.exception.BrokerUnavailableException;
import core_backend.repository.KycDocumentRepository;
import core_backend.repository.UserRepository;
import core_backend.storage.StorageService;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class KycDocumentService {

    private final KycDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final UploadValidator uploadValidator;
    private final StorageService storageService;
    private final KycDocumentPublisher publisher;

    public KycDocument uploadDocument(MultipartFile file, String userEmail) throws IOException {
        User user = findUser(userEmail);
        byte[] content = file.getBytes();
        ImageType type = uploadValidator.validate(content);

        String location = storageService.store(content, type.getExtension());
        KycDocument document = save(user, location);
        try {
            publisher.publish(document);
        } catch (AmqpException | CallNotPermittedException e) {
            // Nothing would ever pick this document up again, so undo it and let the client retry.
            documentRepository.delete(document);
            storageService.delete(location);
            throw new BrokerUnavailableException(e);
        }
        log.info("Document {} queued for OCR", document.getId());
        return document;
    }

    public List<KycDocument> getUserDocuments(String userEmail) {
        return documentRepository.findByUserId(findUser(userEmail).getId());
    }

    private KycDocument save(User user, String location) {
        try {
            return documentRepository.save(KycDocument.builder()
                    .user(user)
                    .filePath(location)
                    .status(DocumentStatus.PENDING)
                    .build());
        } catch (RuntimeException e) {
            storageService.delete(location);
            throw e;
        }
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
    }
}
