package core_backend.entity;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static core_backend.entity.DocumentStatus.MANUAL_REVIEW;
import static core_backend.entity.DocumentStatus.PENDING;
import static core_backend.entity.DocumentStatus.PROCESSING;
import static core_backend.entity.DocumentStatus.REJECTED;
import static core_backend.entity.DocumentStatus.VERIFIED;
import static org.assertj.core.api.Assertions.assertThat;

class DocumentStatusTest {

    @Test
    void allowsOnlyForwardTransitions() {
        assertAllowed(PENDING, EnumSet.of(PROCESSING, MANUAL_REVIEW, VERIFIED, REJECTED));
        assertAllowed(PROCESSING, EnumSet.of(MANUAL_REVIEW, VERIFIED, REJECTED));
        assertAllowed(MANUAL_REVIEW, EnumSet.of(VERIFIED, REJECTED));
        assertAllowed(VERIFIED, EnumSet.noneOf(DocumentStatus.class));
        assertAllowed(REJECTED, EnumSet.noneOf(DocumentStatus.class));
    }

    private static void assertAllowed(DocumentStatus from, EnumSet<DocumentStatus> allowed) {
        for (DocumentStatus next : DocumentStatus.values()) {
            assertThat(from.canMoveTo(next)).as("%s -> %s", from, next).isEqualTo(allowed.contains(next));
        }
    }
}
