package core_backend.review;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ResolutionRequest(@NotNull ReviewOutcome outcome, @NotBlank @Size(max = 500) String note) {
}
