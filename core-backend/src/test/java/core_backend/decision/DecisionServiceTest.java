package core_backend.decision;

import core_backend.messaging.DocumentOcrCompleted;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DecisionServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 6, 15);

    private final DecisionService service = new DecisionService(0.8);

    @ParameterizedTest
    @CsvSource({
            // number, expiry date, confidence, outcome, reason
            "10000000146, 2030-01-01, 0.80, VERIFIED,",
            "10000000146, 2026-06-15, 0.95, VERIFIED,",
            "10000000146, 2026-06-14, 0.95, REJECTED, DOCUMENT_EXPIRED",
            "10000000146, 2030-01-01, 0.79, MANUAL_REVIEW, LOW_CONFIDENCE",
            "10000000146, 2020-01-01, 0.79, MANUAL_REVIEW, LOW_CONFIDENCE",
            ", 2030-01-01, 0.95, REJECTED, NO_DOCUMENT_NUMBER",
            ", , 0.00, MANUAL_REVIEW, LOW_CONFIDENCE",
            "10000000147, 2030-01-01, 0.95, MANUAL_REVIEW, INVALID_CHECKSUM",
            "00000000000, 2030-01-01, 0.95, MANUAL_REVIEW, INVALID_CHECKSUM",
            "10000000146, , 0.95, MANUAL_REVIEW, EXPIRY_DATE_NOT_FOUND",
    })
    void decides(String number, LocalDate expiryDate, double confidence, String outcome, String reason) {
        var result = new DocumentOcrCompleted(UUID.randomUUID(),
                new DocumentOcrCompleted.Fields(number, null, expiryDate), confidence, 5);

        Decision decision = service.decide(result, TODAY);

        assertThat(decision.outcome().name()).isEqualTo(outcome);
        assertThat(decision.reason()).isEqualTo(reason);
    }
}
