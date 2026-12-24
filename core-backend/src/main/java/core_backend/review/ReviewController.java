package core_backend.review;

import core_backend.entity.User;
import core_backend.service.ImageType;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Manual review. SecurityConfig restricts these paths to admins. */
@RestController
@RequestMapping("/api/v1/reviews")
@RequiredArgsConstructor
public class ReviewController {

    private final ReviewService reviewService;

    @GetMapping
    public List<ReviewItem> openReviews() {
        return reviewService.openReviews();
    }

    @GetMapping("/{documentId}")
    public ReviewItem openReview(@PathVariable UUID documentId) {
        return reviewService.openReview(documentId);
    }

    @GetMapping("/{documentId}/image")
    public ResponseEntity<byte[]> image(@PathVariable UUID documentId) {
        byte[] content = reviewService.image(documentId);
        MediaType type = ImageType.detect(content)
                .map(image -> image == ImageType.PNG ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                .orElse(MediaType.APPLICATION_OCTET_STREAM);
        return ResponseEntity.ok().contentType(type).body(content);
    }

    @PostMapping("/{documentId}/resolution")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resolve(@PathVariable UUID documentId, @Valid @RequestBody ResolutionRequest request,
                        @AuthenticationPrincipal User reviewer) {
        reviewService.resolve(documentId, request, reviewer);
    }
}
