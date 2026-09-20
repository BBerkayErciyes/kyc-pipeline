package core_backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import core_backend.config.RabbitMQConfig;
import core_backend.entity.DocumentStatus;
import core_backend.entity.KycDocument;
import core_backend.repository.KycDocumentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RabbitMQResultListener {

    private final KycDocumentRepository documentRepository;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @RabbitListener(queues = RabbitMQConfig.RESULT_QUEUE)
    public void receiveAiResult(String jsonMessage) {
        try {
            // Doğrudan String olarak gelen JSON verisini parse ediyoruz
            JsonNode rootNode = objectMapper.readTree(jsonMessage);
            
            UUID documentId = UUID.fromString(rootNode.get("documentId").asText());
            String status = rootNode.get("status").asText();
            JsonNode extractedData = rootNode.get("extractedData");

            KycDocument document = documentRepository.findById(documentId).orElse(null);
            
            if (document != null) {
                document.setStatus(DocumentStatus.valueOf(status));
                
                Map<String, Object> dataMap = objectMapper.convertValue(
                        extractedData, 
                        new TypeReference<Map<String, Object>>() {}
                );
                document.setExtractedData(dataMap); 
                
                documentRepository.save(document);
                
                System.out.println("✅ AI Result Processed Successfully! DB Updated for ID: " + documentId);
            }

        } catch (Exception e) {
            System.err.println("❌ Error processing result from RabbitMQ: " + e.getMessage());
        }
    }
}