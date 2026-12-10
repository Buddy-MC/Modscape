package org.kylepitcock.legacyconnector.v1_20_1.ui;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/** The status screen's strings exist in both languages (the rest of the legacy language files is much larger in English). */
class StatusLangTest {
    private static Set<String> statusKeys(String path) throws IOException {
        try (InputStream in = StatusLangTest.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing resource " + path);
            JsonObject root = JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            Set<String> keys = new TreeSet<>();
            for (String key : root.keySet()) {
                if (key.startsWith("legacyconnector.status.")) keys.add(key);
            }
            return keys;
        }
    }

    @Test
    void everyStatusStringIsTranslated() throws IOException {
        Set<String> en = statusKeys("/assets/legacyconnector/lang/en_us.json");
        Set<String> zh = statusKeys("/assets/legacyconnector/lang/zh_cn.json");
        Set<String> missingZh = new TreeSet<>(en);
        missingZh.removeAll(zh);
        Set<String> missingEn = new TreeSet<>(zh);
        missingEn.removeAll(en);
        assertTrue(missingZh.isEmpty(), "missing in zh_cn: " + missingZh);
        assertTrue(missingEn.isEmpty(), "missing in en_us: " + missingEn);
        assertTrue(en.contains("legacyconnector.status.tab.jei"));
        assertTrue(en.contains("legacyconnector.status.registry.title"));
    }
}
