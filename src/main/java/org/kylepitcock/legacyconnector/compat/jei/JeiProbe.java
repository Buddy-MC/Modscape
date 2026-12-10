package org.kylepitcock.legacyconnector.compat.jei;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Side-neutral hand-off between the JEI plugin and the status screen. The plugin (only loaded when JEI is installed) installs the runtime
 * and a counter; this class imports no JEI type, so the screen can call {@link #present()} on a pack without JEI without failing to load.
 * The recipe counts are computed once per runtime and cached.
 */
public final class JeiProbe {
    private static volatile Object runtime;
    private static volatile Supplier<Map<String, Integer>> counter;
    private static volatile Map<String, Integer> counts = Map.of();
    private static volatile boolean counted;

    private JeiProbe() {
    }

    public static void install(Object jeiRuntime, Supplier<Map<String, Integer>> recipeCounter) {
        runtime = jeiRuntime;
        counter = recipeCounter;
        counts = Map.of();
        counted = false;
    }

    public static void clear() {
        runtime = null;
        counter = null;
        counts = Map.of();
        counted = false;
    }

    /** True once JEI's runtime is available (JEI started, usually after a world is open). */
    public static boolean present() {
        return runtime != null;
    }

    /** Recipes JEI shows, by namespace; computed once, empty when JEI is absent or not ready. */
    public static synchronized Map<String, Integer> counts() {
        if (runtime == null) return Map.of();
        if (!counted) {
            try {
                Map<String, Integer> value = counter == null ? Map.of() : counter.get();
                counts = value == null ? Map.of() : value;
            } catch (RuntimeException | LinkageError e) {
                counts = Map.of();
            }
            counted = true;
        }
        return counts;
    }
}
