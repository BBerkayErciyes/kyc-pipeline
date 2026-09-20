package core_backend.controller;

import core_backend.entity.KycDocument;
import core_backend.service.KycDocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/kyc")
@RequiredArgsConstructor
public class KycDocumentController {

    private final KycDocumentService kycDocumentService;

    @PostMapping("/upload")
    public ResponseEntity<Map<String, Object>> uploadDocument(
            @RequestParam("file") MultipartFile file,
            Authentication authentication
    ) throws IOException {
        
        String userEmail = authentication.getName();
        KycDocument savedDocument = kycDocumentService.uploadDocument(file, userEmail);
        
        Map<String, Object> response = new HashMap<>();
        response.put("message", "Document uploaded successfully");
        response.put("documentId", savedDocument.getId());
        response.put("status", savedDocument.getStatus());
        
        return ResponseEntity.ok(response);
    }

    @GetMapping("/my-documents")
    public ResponseEntity<List<KycDocument>> getMyDocuments(Authentication authentication) {
        String userEmail = authentication.getName();
        return ResponseEntity.ok(kycDocumentService.getUserDocuments(userEmail));
    }
}