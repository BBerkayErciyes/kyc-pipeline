package core_backend.service;

import core_backend.config.RabbitMQConfig;
import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.entity.User;
import core_backend.repository.KycDocumentRepository;
import core_backend.repository.UserRepository;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class KycDocumentService {

    private final KycDocumentRepository documentRepository;
    private final UserRepository userRepository;
    private final RabbitTemplate rabbitTemplate;
    
    private final String UPLOAD_DIR = System.getProperty("user.dir") + "/uploads/";

    @CircuitBreaker(name = "rabbitmqBreaker", fallbackMethod = "fallbackUploadDocument")
    public KycDocument uploadDocument(MultipartFile file, String userEmail) throws IOException {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        File directory = new File(UPLOAD_DIR);
        if (!directory.exists()) {
            directory.mkdirs();
        }

        String fileName = UUID.randomUUID().toString() + "_" + file.getOriginalFilename();
        Path filePath = Paths.get(UPLOAD_DIR + fileName);
        Files.write(filePath, file.getBytes());

        KycDocument document = KycDocument.builder()
                .user(user)
                .filePath(filePath.toString())
                .status(DocumentStatus.PENDING)
                .build();
        document = documentRepository.save(document);

        Map<String, String> queueMessage = new HashMap<>();
        queueMessage.put("documentId", document.getId().toString());
        queueMessage.put("filePath", document.getFilePath());

        rabbitTemplate.convertAndSend(RabbitMQConfig.REQUEST_QUEUE, queueMessage);
        System.out.println("Document successfully published to RabbitMQ! ID: " + document.getId());

        return document;
    }

    public KycDocument fallbackUploadDocument(MultipartFile file, String userEmail, Exception ex) {
        System.err.println("WARNING: RabbitMQ is down or unreachable! Activating Fallback Plan. Error: " + ex.getMessage());
        
        User user = userRepository.findByEmail(userEmail).orElseThrow();
        
        KycDocument document = KycDocument.builder()
                .user(user)
                .filePath("SYSTEM_ERROR_COULD_NOT_SAVE_FILE")
                .status(DocumentStatus.REJECTED) 
                .build();
                
        return documentRepository.save(document);
    }

    public List<KycDocument> getUserDocuments(String userEmail) {
        User user = userRepository.findByEmail(userEmail)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        return documentRepository.findByUserId(user.getId());
    }
}