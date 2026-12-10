package org.kylepitcock.legacyconnector.v1_20_1.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StatusReportTest {
    private static final String REPORT = """
            {"schema":1,"fileName":"m.jar","sourceVersion":"1.20.1","classes":10,"unresolved":1,"softLinked":2,
             "mods":[{"id":"m","name":"M","version":"1.0","legacyId":"m"}],
             "mixins":{"classes":3,"dropped":1,"relocated":2,"repaired":1,"atDropped":0,
                       "droppedClasses":["a/B"],"hooks":["a.B#x()V -> y"]},
             "data":{"total":5,"counts":{"recipe":4,"tag":1}}}
            """;

    @Test
    void parsesMixinDataAndLoadAndFeatureHealthSeparately() {
        StatusReport report = StatusReport.parse(REPORT);
        assertNotNull(report);
        assertEquals("m", report.modId());
        assertEquals(10, report.classes);
        // Unresolved references are a load failure; dropped mixins are degraded features, not a load failure.
        assertEquals(2, report.loadStatus());
        assertEquals(2, report.featureSeverity());
        assertNotNull(report.mixins);
        assertEquals(3, report.mixins.classes);
        assertEquals(1, report.mixins.dropped);
        assertEquals(2, report.mixins.relocated);
        assertEquals(java.util.List.of("a/B"), report.mixins.droppedClasses);
        assertEquals(java.util.List.of("a.B#x()V -> y"), report.mixins.hooks);
        assertNotNull(report.data);
        assertEquals(5, report.data.total);
        assertEquals(4, report.data.counts.get("recipe"));
    }

    @Test
    void softLinksDegradeFeaturesWithoutFailingTheLoad() {
        StatusReport report = StatusReport.parse("""
                {"fileName":"s.jar","sourceVersion":"1.20.1","classes":1,"unresolved":0,"softLinked":2,
                 "mods":[{"id":"s","name":"S"}]}
                """);
        assertNotNull(report);
        assertEquals(0, report.loadStatus());
        assertEquals(1, report.featureSeverity());
        assertNull(report.mixins);
        assertNull(report.data);
    }

    @Test
    void cleanReportIsClean() {
        StatusReport report = StatusReport.parse("""
                {"fileName":"c.jar","sourceVersion":"1.20.1","classes":1,"unresolved":0,"softLinked":0,
                 "mixins":{"classes":1,"dropped":0},"data":{"total":0,"counts":{}},"mods":[{"id":"c"}]}
                """);
        assertNotNull(report);
        assertEquals(0, report.loadStatus());
        assertEquals(0, report.featureSeverity());
        assertEquals(0, report.data.total);
        assertTrue(report.data.counts.isEmpty());
    }

    @Test
    void invalidJsonIsNotAReport() {
        assertNull(StatusReport.parse("not json"));
        assertNull(StatusReport.parse("[]"));
    }
}
