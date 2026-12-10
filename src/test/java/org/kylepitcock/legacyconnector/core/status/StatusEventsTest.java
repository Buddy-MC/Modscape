package org.kylepitcock.legacyconnector.core.status;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class StatusEventsTest {
    @BeforeEach
    void reset() {
        StatusEvents.clear();
    }

    @Test
    void deduplicatesByModCodeAndSymbol() {
        StatusEvents.record(StatusEvents.Severity.WARN, StatusEvents.CATEGORY_LAYER_RUNTIME, "mod", "code", "summary", "detail", "symbol");
        StatusEvents.record(StatusEvents.Severity.WARN, StatusEvents.CATEGORY_LAYER_RUNTIME, "mod", "code", "summary", "detail", "symbol");
        var snapshot = StatusEvents.snapshot();
        assertEquals(1, snapshot.size());
        assertEquals(2, snapshot.get(0).count);
    }

    @Test
    void updateRefreshesTheStateOfAnEvent() {
        StatusEvents.record(StatusEvents.Severity.INFO, StatusEvents.CATEGORY_LAYER_TRANSLATION, "legacyconnector",
                "mixin_audit", "old", "old", "summary");
        StatusEvents.update(StatusEvents.Severity.WARN, StatusEvents.CATEGORY_LAYER_TRANSLATION, "legacyconnector",
                "mixin_audit", "new", "new", "summary");
        var event = StatusEvents.snapshot().get(0);
        assertEquals(StatusEvents.Severity.WARN, event.severity);
        assertEquals("new", event.summary);
        assertEquals(2, event.count);
    }

    @Test
    void sortsBySeverityThenAge() {
        StatusEvents.record(StatusEvents.Severity.INFO, StatusEvents.CATEGORY_UNKNOWN, "m", "info", "i", "", "1");
        StatusEvents.record(StatusEvents.Severity.ERROR, StatusEvents.CATEGORY_UNKNOWN, "m", "error", "e", "", "2");
        StatusEvents.record(StatusEvents.Severity.WARN, StatusEvents.CATEGORY_UNKNOWN, "m", "warn", "w", "", "3");
        var snapshot = StatusEvents.snapshot();
        assertEquals(StatusEvents.Severity.ERROR, snapshot.get(0).severity);
        assertEquals(StatusEvents.Severity.WARN, snapshot.get(1).severity);
        assertEquals(StatusEvents.Severity.INFO, snapshot.get(2).severity);
    }

    @Test
    void evictsTheOldestEventBeyondTheCap() {
        for (int i = 0; i < StatusEvents.MAX_EVENTS + 5; i++) {
            StatusEvents.record(StatusEvents.Severity.INFO, StatusEvents.CATEGORY_UNKNOWN, "m", "code" + i, "s", "", "sym" + i);
        }
        var snapshot = StatusEvents.snapshot();
        assertEquals(StatusEvents.MAX_EVENTS, snapshot.size());
        assertFalse(snapshot.stream().anyMatch(e -> e.code.equals("code0")));
        assertTrue(snapshot.stream().anyMatch(e -> e.code.equals("code" + (StatusEvents.MAX_EVENTS + 4))));
    }

    @Test
    void neverThrowsOnMissingFields() {
        assertDoesNotThrow(() -> StatusEvents.record(null, null, null, null, null, null, null));
        assertDoesNotThrow(() -> StatusEvents.update(StatusEvents.Severity.WARN, null, null, "code", null, null, null));
    }
}
