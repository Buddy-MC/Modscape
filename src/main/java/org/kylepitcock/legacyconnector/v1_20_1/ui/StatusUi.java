package org.kylepitcock.legacyconnector.v1_20_1.ui;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/**
 * Entry points of the status screen: the M key, a button on the pause screen. Key conflicts are reported, never resolved silently: the
 * other mod's binding is left untouched and the screen shows which action also uses the key. {@code /legacyconnector status} and the
 * Alt+M rebind follow in the next milestone.
 */
public final class StatusUi {
    private static KeyMapping statusKey;
    private static boolean conflictChecked;
    private static String conflict;

    private StatusUi() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(StatusUi::registerKeys);
        NeoForge.EVENT_BUS.addListener(StatusUi::onClientTick);
        NeoForge.EVENT_BUS.addListener(StatusUi::onScreenInit);
    }

    private static void registerKeys(RegisterKeyMappingsEvent event) {
        statusKey = new KeyMapping("key.legacyconnector.status", KeyConflictContext.IN_GAME,
                InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.legacyconnector");
        event.register(statusKey);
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

    /**
     * The actions another key mapping of the same physical key would run, comma separated; {@code null} when M is free. Computed once, after
     * every mod has registered its mappings (the first time the screen asks for it).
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
        }
        return conflict;
    }
}
