package legacyconnector.v1_20_1.net.minecraftforge.client.gui.overlay;

import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Forge 1.20.1's vanilla HUD overlays. NeoForge 1.21.1 has its own (differently cut) list of layers: several 1.20.1 overlays
 * are drawn by one 1.21.1 layer (the vignette, spyglass, helmet, frostbite and portal overlays are all in
 * {@code camera_overlays}). The 1.20.1 identity must stay distinct — mods build sets or maps of {@code id()} and
 * {@code Set.of} rejects duplicates — so {@code id()} is the 1.20.1 id ({@code minecraft:vignette}), while
 * {@link #layer()} is the 1.21.1 layer that draws it ({@code minecraft:camera_overlays}).
 */
public enum VanillaGuiOverlay {
    VIGNETTE("vignette", VanillaGuiLayers.CAMERA_OVERLAYS),
    SPYGLASS("spyglass", VanillaGuiLayers.CAMERA_OVERLAYS),
    HELMET("helmet", VanillaGuiLayers.CAMERA_OVERLAYS),
    FROSTBITE("frostbite", VanillaGuiLayers.CAMERA_OVERLAYS),
    PORTAL("portal", VanillaGuiLayers.CAMERA_OVERLAYS),
    HOTBAR("hotbar", VanillaGuiLayers.HOTBAR),
    CROSSHAIR("crosshair", VanillaGuiLayers.CROSSHAIR),
    BOSS_EVENT_PROGRESS("boss_event_progress", VanillaGuiLayers.BOSS_OVERLAY),
    PLAYER_HEALTH("player_health", VanillaGuiLayers.PLAYER_HEALTH),
    ARMOR_LEVEL("armor_level", VanillaGuiLayers.ARMOR_LEVEL),
    FOOD_LEVEL("food_level", VanillaGuiLayers.FOOD_LEVEL),
    MOUNT_HEALTH("mount_health", VanillaGuiLayers.VEHICLE_HEALTH),
    AIR_LEVEL("air_level", VanillaGuiLayers.AIR_LEVEL),
    JUMP_BAR("jump_bar", VanillaGuiLayers.JUMP_METER),
    EXPERIENCE_BAR("experience_bar", VanillaGuiLayers.EXPERIENCE_BAR),
    ITEM_NAME("item_name", VanillaGuiLayers.SELECTED_ITEM_NAME),
    DEBUG_TEXT("debug_text", VanillaGuiLayers.DEBUG_OVERLAY),
    FPS_GRAPH("fps_graph", VanillaGuiLayers.DEBUG_OVERLAY),
    POTION_ICONS("potion_icons", VanillaGuiLayers.EFFECTS),
    SUBTITLES("subtitles", VanillaGuiLayers.SUBTITLE_OVERLAY),
    TITLE_TEXT("title_text", VanillaGuiLayers.TITLE),
    SCOREBOARD("scoreboard", VanillaGuiLayers.SCOREBOARD_SIDEBAR),
    CHAT_PANEL("chat_panel", VanillaGuiLayers.CHAT),
    PLAYER_LIST("player_list", VanillaGuiLayers.TAB_LIST),
    RECORD_OVERLAY("record_overlay", VanillaGuiLayers.OVERLAY_MESSAGE),
    SLEEP_FADE("sleep_fade", VanillaGuiLayers.SLEEP_OVERLAY);

    private final ResourceLocation id;
    private final ResourceLocation layer;
    private final NamedGuiOverlay type;

    VanillaGuiOverlay(String id, ResourceLocation layer) {
        this.id = ResourceLocation.withDefaultNamespace(id);
        this.layer = layer;
        this.type = new NamedGuiOverlay(this.id, (gui, graphics, partialTick, width, height) -> {
        });
    }

    /** The 1.20.1 overlay id mods register, hide and compare. */
    public ResourceLocation id() {
        return id;
    }

    /** The 1.21.1 layer that draws this overlay (several overlays can share one). */
    public ResourceLocation layer() {
        return layer;
    }

    public NamedGuiOverlay type() {
        return type;
    }

    /** The overlay a NeoForge layer id stands for (the first constant mapped to it), or null for a layer of a mod. */
    public static VanillaGuiOverlay byLayer(ResourceLocation layer) {
        for (VanillaGuiOverlay o : values()) if (o.layer.equals(layer)) return o;
        return null;
    }
}
