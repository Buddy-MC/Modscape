package org.kylepitcock.legacyconnector.v1_20_1.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.StringArgumentType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import org.kylepitcock.legacyconnector.core.LegacyConfig;
import org.kylepitcock.legacyconnector.core.status.StatusEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Entry points of the status screen: the M key, a button on the pause screen and {@code /legacyconnector status [mod]}. The key and its
 * modifier come from {@code config/legacyconnector.properties} ({@code ui.statusKey}, {@code ui.statusKeyModifier}). Key conflicts are
 * reported, never resolved silently: the other mod's binding is left untouched and the screen offers to move only our own binding to
 * Alt+&lt;key&gt;. Every conflict is also a live event of the screen.
 */
public final class StatusUi {
    private static final Logger LOG = LoggerFactory.getLogger("LegacyConnector/StatusUi");
    private static KeyMapping statusKey;
    private static boolean conflictChecked;
    private static String conflict;
    private static boolean rebound;

    private StatusUi() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(StatusUi::registerKeys);
        NeoForge.EVENT_BUS.addListener(StatusUi::onClientTick);
        NeoForge.EVENT_BUS.addListener(StatusUi::onScreenInit);
        NeoForge.EVENT_BUS.addListener(StatusUi::onRegisterCommands);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        InputConstants.Key key = configuredKey();
        KeyModifier modifier = configuredModifier();
        statusKey = new KeyMapping("key.legacyconnector.status", KeyConflictContext.IN_GAME, modifier, key.getType(),
                key.getValue(), "key.categories.legacyconnector");
        event.register(statusKey);
    }

    /** {@code ui.statusKey}: a GLFW key name as in options.txt; unknown values fall back to M. */
    private static InputConstants.Key configuredKey() {
        String name = LegacyConfig.currentValue("ui.statusKey", "key.keyboard.m");
        try {
            InputConstants.Key key = InputConstants.getKey(name);
            if (key != InputConstants.UNKNOWN) return key;
        } catch (RuntimeException ignored) {
        }
        LOG.warn("ui.statusKey '{}' is not a known key; using M", name);
        return InputConstants.getKey("key.keyboard.m");
    }

    /** {@code ui.statusKeyModifier}: none, alt, shift or ctrl. */
    private static KeyModifier configuredModifier() {
        String value = LegacyConfig.currentValue("ui.statusKeyModifier", "none").toUpperCase(Locale.ROOT);
        try {
            return KeyModifier.valueOf(value);
        } catch (IllegalArgumentException e) {
            LOG.warn("ui.statusKeyModifier '{}' is not none/alt/shift/ctrl; using none", value);
            return KeyModifier.NONE;
        }
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        if (statusKey == null) return;
        if (!statusKey.consumeClick()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen == null) minecraft.setScreen(new LegacyStatusScreen());
    }

    private static void onScreenInit(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof PauseScreen pause)) return;
        event.addListener(Button.builder(Component.translatable("legacyconnector.status.open"),
                        button -> Minecraft.getInstance().setScreen(new LegacyStatusScreen()))
                .bounds(pause.width / 2 - 100, pause.height - 30, 200, 20)
                .build());
    }

    /** {@code /legacyconnector status [mod]}: the guaranteed entry point that does not depend on the key. */
    private static void onRegisterCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("legacyconnector")
                .then(Commands.literal("status")
                        .executes(ctx -> open(null))
                        .then(Commands.argument("mod", StringArgumentType.string())
                                .executes(ctx -> open(StringArgumentType.getString(ctx, "mod"))))));
    }

    private static int open(String mod) {
        Minecraft minecraft = Minecraft.getInstance();
        minecraft.execute(() -> minecraft.setScreen(mod == null ? new LegacyStatusScreen() : new LegacyStatusScreen(mod)));
        return 1;
    }

    /**
     * The actions another key mapping of the same physical key would run, comma separated; {@code null} when the key is free. Computed
     * once, after every mod has registered its mappings (the first time the screen asks for it).
     */
    public static String keyConflict() {
        if (conflictChecked) return conflict;
        Minecraft minecraft = Minecraft.getInstance();
        if (statusKey == null || minecraft.options == null) return null;
        conflictChecked = true;
        List<String> names = new ArrayList<>();
        InputConstants.Key key = statusKey.getKey();
        if (key == null || key == InputConstants.UNKNOWN) return null;
        for (KeyMapping mapping : minecraft.options.keyMappings) {
            if (mapping == statusKey || mapping.getKey() == null) continue;
            if (!key.equals(mapping.getKey())) continue;
            String name = mapping.getTranslatedKeyMessage().getString();
            if (!name.isBlank() && !names.contains(name)) names.add(name);
        }
        if (!names.isEmpty()) {
            if (names.size() > 4) names = new ArrayList<>(names.subList(0, 4));
            conflict = String.join(", ", names);
            StatusEvents.record(StatusEvents.Severity.WARN, StatusEvents.CATEGORY_ENVIRONMENT, StatusEvents.LAYER,
                    "key_conflict", "Key conflict: the status key is used by another mod",
                    "M/" + key.getName() + " is also bound to " + conflict + "; pressing it may run both actions. Only our own binding "
                            + "can be moved, via the screen or ui.statusKey/ui.statusKeyModifier in the config.",
                    "key:" + key.getName());
        }
        return conflict;
    }

    /** Moves only our own binding to Alt+&lt;current key&gt; and persists it; the other mod's binding is never touched. */
    public static void rebindToAlt() {
        if (statusKey == null) return;
        InputConstants.Key key = statusKey.getKey();
        statusKey.setKeyModifierAndCode(KeyModifier.ALT, key);
        try {
            LegacyConfig.save(Map.of("ui.statusKey", key.getName(), "ui.statusKeyModifier", "alt"));
        } catch (IOException | RuntimeException e) {
            LOG.warn("Could not persist the rebound status key: {}", e.toString());
        }
        conflict = null;
        conflictChecked = true;
        rebound = true;
        StatusEvents.record(StatusEvents.Severity.INFO, StatusEvents.CATEGORY_ENVIRONMENT, StatusEvents.LAYER,
                "key_rebound", "Status key rebound to Alt+" + key.getName(),
                "Only the layer's own key binding moved; the other mod's binding is untouched.", "key:" + key.getName());
    }

    /** True after the player chose "Rebind to Alt+M" in this session. */
    public static boolean rebound() {
        return rebound;
    }

    /** The current binding as text (for the banner), e.g. {@code Alt+M}; the key message already includes the modifier. */
    public static String currentBinding() {
        return statusKey == null ? "M" : statusKey.getTranslatedKeyMessage().getString();
    }
}
