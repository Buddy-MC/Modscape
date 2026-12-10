package org.kylepitcock.legacyconnector.v1_20_1.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.kylepitcock.legacyconnector.core.LegacyConfig;
import org.kylepitcock.legacyconnector.core.status.StatusEvents;
import org.lwjgl.glfw.GLFW;

/**
 * The mod status screen (M): a list of loaded mods on the left and Overview / Problems / Mixins / Raw report on the right.
 * Everything comes from the loader's per-jar report plus the live {@link StatusEvents} ring; the screen never edits a mod, contains no
 * per-mod branch, and reads its data off the render thread (a refresh is F5 or the command). Milestone 2: Mixins tab, live events, key
 * conflict banner with "Rebind to Alt+key", and the {@code /legacyconnector status [mod]} entry point.
 */
public final class LegacyStatusScreen extends Screen {
    private static final int ROW = 22;
    private static final int LINE = 11;
    private static final int WHITE = 0xFFE6EEF7;
    private static final int TEXT = 0xFFD6E2EF;
    private static final int GRAY = 0xFF8DA2B8;
    private static final int BLUE = 0xFF5AA9FF;
    private static final int GREEN = 0xFF5EE6A8;
    private static final int AMBER = 0xFFFFC861;
    private static final int RED = 0xFFFF7B8A;
    private static final int PANEL = 0x88101822;

    private final List<StatusReport> reports = new ArrayList<>();
    private final List<StatusReport> filtered = new ArrayList<>();
    private final String initialMod;
    private EditBox search;
    private boolean loading = true;
    private String loadError;
    private String conflict;
    private boolean reboundNotice;
    private boolean preselected;
    private int selected;
    private int tab;
    /** 0 = translated only (default), 1 = native only, 2 = all. */
    private int typeFilter;
    private double listScroll;
    private double detailScroll;
    private int detailMax;
    private List<StatusEvents.Event> events = List.of();
    private final Map<String, Integer> liveSeverityByMod = new HashMap<>();
    private CompletableFuture<Map<String, RegistryProbe.Counts>> registry = RegistryProbe.snapshot();
    private Map<String, RegistryProbe.Counts> registryCounts;
    private Throwable registryError;
    private long copiedUntil;
    private long zoomNoticeUntil;
    /** Drawn scale on top of the GUI scale: 1 is the vanilla size, smaller shows more content (see {@code ui.scale}). */
    private float zoom = 1f;

    public LegacyStatusScreen() {
        this(null);
    }

    /** @param initialMod a mod id or name to filter to (the command's optional argument), or null for the usual list. */
    public LegacyStatusScreen(String initialMod) {
        super(Component.translatable("legacyconnector.status.title"));
        this.initialMod = initialMod;
        load(false);
    }

    private void load(boolean reload) {
        loading = true;
        CompletableFuture<List<StatusReport>> future = reload ? StatusReportIndex.reloadAsync() : StatusReportIndex.loadAsync();
        future.whenComplete((list, error) -> Minecraft.getInstance().execute(() -> install(list, error)));
    }

    private void install(List<StatusReport> list, Throwable error) {
        loading = false;
        loadError = error == null ? null : error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
        reports.clear();
        if (error == null && list != null) reports.addAll(list);
        if (initialMod != null && !preselected) {
            preselected = true;
            typeFilter = 2;
            if (search != null) search.setValue(initialMod);
            selected = 0;
        }
        applyFilter();
        if (search != null) search.setFocused(false);
    }

    private void refresh() {
        if (loading) return;
        registryCounts = null;
        registryError = null;
        registry = RegistryProbe.reload();
        watchRegistry(registry);
        load(true);
    }

    /** {@code ui.scale}: auto caps the effective GUI scale at 3 (a bigger window no longer makes the text huge); a number
     * between 0.5 and 1.5 is applied on top of the current GUI scale. */
    private void updateZoom() {
        String configured = LegacyConfig.currentValue("ui.scale", "auto");
        if ("auto".equalsIgnoreCase(configured)) {
            double guiScale = Math.max(1.0, Minecraft.getInstance().getWindow().getGuiScale());
            zoom = (float) Math.min(1.0, 3.0 / guiScale);
        } else {
            try {
                zoom = Mth.clamp(Float.parseFloat(configured), 0.5f, 1.5f);
            } catch (NumberFormatException e) {
                zoom = 1f;
            }
        }
    }

    private int viewWidth() {
        return Math.max(1, Math.round(width / zoom));
    }

    private int viewHeight() {
        return Math.max(1, Math.round(height / zoom));
    }

    /** A view coordinate as the logical coordinate the scissor API expects (it multiplies by the GUI scale itself). */
    private int screenX(int viewX) {
        return Math.round(viewX * zoom);
    }

    private int screenY(int viewY) {
        return Math.round(viewY * zoom);
    }

    private void placeSearch() {
        if (search != null) search.setX(Math.max(120, viewWidth() - 224));
    }

    @Override
    protected void init() {
        updateZoom();
        search = new EditBox(font, Math.max(120, viewWidth() - 224), 14, 210, 18,
                Component.translatable("legacyconnector.status.search"));
        search.setMaxLength(80);
        search.setResponder(value -> applyFilter());
        addRenderableWidget(search);
        conflict = StatusUi.keyConflict();
        if (initialMod != null) {
            typeFilter = 2;
            search.setValue(initialMod);
        }
        watchRegistry(registry);
        applyFilter();
    }

    private void watchRegistry(CompletableFuture<Map<String, RegistryProbe.Counts>> future) {
        future.whenComplete((counts, error) -> Minecraft.getInstance().execute(() -> {
            registryCounts = counts;
            registryError = error;
        }));
    }

    private void applyFilter() {
        String query = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        filtered.clear();
        for (StatusReport report : reports) {
            if (typeFilter == 0 && !report.translated) continue;
            if (typeFilter == 1 && report.translated) continue;
            if (query.isEmpty()
                    || report.displayName().toLowerCase(Locale.ROOT).contains(query)
                    || report.modId().toLowerCase(Locale.ROOT).contains(query)
                    || report.fileName.toLowerCase(Locale.ROOT).contains(query)) {
                filtered.add(report);
            }
        }
        if (selected >= filtered.size()) selected = Math.max(0, filtered.size() - 1);
        if (selected < 0) selected = 0;
        listScroll = 0;
    }

    private StatusReport current() {
        return selected >= 0 && selected < filtered.size() ? filtered.get(selected) : null;
    }

    private int headerBottom() {
        int y = 40;
        if (conflict != null) y += 20;
        if (reboundNotice) y += 16;
        if (loadError != null) y += 18;
        return y;
    }

    private int listX() {
        return 12;
    }

    private int listWidth() {
        return Mth.clamp(viewWidth() / 3, 180, 300);
    }

    private int chipsTop() {
        return headerBottom() + 4;
    }

    private int listTop() {
        return chipsTop() + 20;
    }

    private String[] chipLabels() {
        return new String[] {
                Component.translatable("legacyconnector.status.filter.translated").getString(),
                Component.translatable("legacyconnector.status.filter.native").getString(),
                Component.translatable("legacyconnector.status.filter.all").getString()};
    }

    private int[] chipStarts() {
        String[] labels = chipLabels();
        int[] starts = new int[labels.length];
        int x = listX();
        for (int i = 0; i < labels.length; i++) {
            starts[i] = x;
            x += font.width(labels[i]) + 16;
        }
        return starts;
    }

    private int detailX() {
        return listX() + listWidth() + 12;
    }

    private int detailWidth() {
        return viewWidth() - 14 - detailX();
    }

    private int tabsTop() {
        return headerBottom() + 4;
    }

    /** The tabs wrap to a second row when they do not fit the detail pane (narrow windows, long labels). */
    private static final int TAB_ROW = 20;

    private List<int[]> tabLayout() {
        String[] labels = tabLabels();
        List<int[]> out = new ArrayList<>();
        int x = detailX();
        int y = tabsTop();
        int right = detailX() + detailWidth();
        for (int i = 0; i < labels.length; i++) {
            int w = font.width(labels[i]);
            if (x > detailX() && x + w > right) {
                x = detailX();
                y += TAB_ROW;
            }
            out.add(new int[] {x, y, i});
            x += w + 14;
        }
        return out;
    }

    private int tabRowCount() {
        int last = tabsTop();
        for (int[] position : tabLayout()) last = Math.max(last, position[1]);
        return (last - tabsTop()) / TAB_ROW + 1;
    }

    private int contentTop() {
        return tabsTop() + tabRowCount() * TAB_ROW + 4;
    }

    private int bottom() {
        return viewHeight() - 18;
    }

    private String[] tabLabels() {
        return new String[] {
                Component.translatable("legacyconnector.status.tab.overview").getString(),
                Component.translatable("legacyconnector.status.tab.problems").getString(),
                Component.translatable("legacyconnector.status.tab.mixins").getString(),
                Component.translatable("legacyconnector.status.tab.data").getString(),
                Component.translatable("legacyconnector.status.tab.registry").getString(),
                Component.translatable("legacyconnector.status.tab.jei").getString(),
                Component.translatable("legacyconnector.status.tab.raw").getString()};
    }

    /** The "Rebind to Alt+key" hit box next to the conflict line, or null when there is nothing to offer. */
    private int[] rebindRect() {
        if (conflict == null || StatusUi.rebound()) return null;
        String text = Component.translatable("legacyconnector.status.keyconflict", conflict).getString();
        int x = 16 + font.width(text) + 12;
        int w = font.width(Component.translatable("legacyconnector.status.keyconflict.rebind").getString()) + 12;
        return new int[] {x, 41, w, 15};
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        events = StatusEvents.snapshot();
        liveSeverityByMod.clear();
        for (StatusEvents.Event event : events) {
            if (!event.isLayerWide()) liveSeverityByMod.merge(event.mod, event.severity.rank, Math::max);
        }
        // Screen.render() would blur the world AFTER our content when called at the end; draw the background (and its blur) first.
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0xF20A0F15);
        int viewMouseX = Math.round(mouseX / zoom);
        int viewMouseY = Math.round(mouseY / zoom);
        graphics.pose().pushPose();
        graphics.pose().scale(zoom, zoom, 1f);
        graphics.drawString(font, title.getString(), 16, 12, WHITE, false);
        String header = loading ? "…" : Component.translatable("legacyconnector.status.header",
                net.minecraft.SharedConstants.getCurrentVersion().getName(), filtered.size(), reports.size()).getString();
        graphics.drawString(font, header, 16, 26, GRAY, false);
        int bannerY = 44;
        if (conflict != null) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.keyconflict", conflict).getString(),
                    16, bannerY - 2, AMBER, false);
            int[] rect = rebindRect();
            if (rect != null) {
                boolean hovered = viewMouseX >= rect[0] && viewMouseX <= rect[0] + rect[2]
                        && viewMouseY >= rect[1] && viewMouseY <= rect[1] + rect[3];
                graphics.fill(rect[0], rect[1], rect[0] + rect[2], rect[1] + rect[3], hovered ? 0xAA3B82F6 : 0x553B82F6);
                graphics.drawString(font, Component.translatable("legacyconnector.status.keyconflict.rebind").getString(),
                        rect[0] + 6, rect[1] + 4, WHITE, false);
            }
            bannerY += 20;
        }
        if (reboundNotice) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.keyconflict.rebound",
                    StatusUi.currentBinding()).getString(), 16, bannerY - 2, GREEN, false);
            bannerY += 16;
        }
        if (loadError != null) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.problems.readerror") + ": " + loadError,
                    16, bannerY - 2, RED, false);
        }

        renderChips(graphics, viewMouseX, viewMouseY);
        graphics.fill(listX() - 4, listTop() - 4, listX() + listWidth() + 4, bottom(), PANEL);
        renderList(graphics, viewMouseX, viewMouseY);
        renderTabs(graphics, viewMouseX, viewMouseY);

        if (loading) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.loading").getString(),
                    detailX(), contentTop(), GRAY, false);
        } else if (filtered.isEmpty()) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.empty").getString(),
                    detailX(), contentTop(), GRAY, false);
        } else {
            renderContent(graphics);
        }

        String footer = Component.translatable("legacyconnector.status.footer").getString();
        if (!events.isEmpty()) footer += Component.translatable("legacyconnector.status.footer.events", events.size()).getString();
        if (System.currentTimeMillis() < copiedUntil) footer += " · " + Component.translatable("legacyconnector.status.copied").getString();
        if (System.currentTimeMillis() < zoomNoticeUntil) {
            footer += " · " + Component.translatable("legacyconnector.status.scale",
                    String.format(Locale.ROOT, "%.2f", zoom)).getString();
        }
        graphics.drawString(font, footer, 16, viewHeight() - 13, GRAY, false);
        for (net.minecraft.client.gui.components.Renderable renderable : renderables) {
            renderable.render(graphics, viewMouseX, viewMouseY, partialTick);
        }
        if (search != null && !search.isFocused() && search.getValue().isEmpty()) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.search").getString(),
                    search.getX() + 6, search.getY() + 5, GRAY, false);
        }
        graphics.pose().popPose();
    }

    private void renderChips(GuiGraphics graphics, int mouseX, int mouseY) {
        String[] labels = chipLabels();
        int[] starts = chipStarts();
        for (int i = 0; i < labels.length; i++) {
            int width = font.width(labels[i]) + 12;
            boolean active = i == typeFilter;
            boolean hovered = mouseX >= starts[i] && mouseX <= starts[i] + width
                    && mouseY >= chipsTop() && mouseY <= chipsTop() + 16;
            graphics.fill(starts[i], chipsTop(), starts[i] + width, chipsTop() + 16,
                    active ? 0x883B82F6 : hovered ? 0x44FFFFFF : PANEL);
            graphics.drawString(font, labels[i], starts[i] + 6, chipsTop() + 4,
                    active ? WHITE : hovered ? TEXT : GRAY, false);
        }
    }

    /** Feature health including live runtime events; separate from {@link StatusReport#loadStatus()}, which the list dot shows. */
    private int featureSeverity(StatusReport report) {
        int worst = report.featureSeverity();
        for (String id : report.ids()) {
            Integer rank = liveSeverityByMod.get(id);
            if (rank != null) worst = Math.max(worst, rank >= 2 ? 2 : 1);
        }
        return worst;
    }

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = listX();
        int w = listWidth();
        graphics.enableScissor(screenX(x), screenY(listTop()), screenX(x + w + 6), screenY(bottom()));
        for (int i = 0; i < filtered.size(); i++) {
            int y = (int) (listTop() + i * ROW - listScroll);
            if (y + ROW < listTop() || y > bottom()) continue;
            StatusReport report = filtered.get(i);
            boolean selectedRow = i == selected;
            boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + ROW - 2;
            if (selectedRow) graphics.fill(x, y, x + w, y + ROW - 2, 0x553B82F6);
            else if (hovered) graphics.fill(x, y, x + w, y + ROW - 2, 0x22FFFFFF);
            // The dot is the load status only; feature health is the separate "!" mark (and the tabs explain it).
            int dot = report.loadStatus() == 2 ? RED : GREEN;
            graphics.fill(x + 6, y + 8, x + 10, y + 12, dot);
            String label = report.displayName() + "  " + report.modId();
            String text = font.plainSubstrByWidth(label, w - 44);
            graphics.drawString(font, text, x + 15, y + 7, selectedRow ? WHITE : TEXT, false);
            if (featureSeverity(report) > 0) {
                graphics.drawString(font, "!", x + w - 26, y + 7, AMBER, false);
            }
            graphics.drawString(font, report.translated ? "T" : "N", x + w - 12, y + 7,
                    report.translated ? BLUE : GRAY, false);
        }
        graphics.disableScissor();
        double max = maxListScroll();
        if (max > 0) {
            int barHeight = (int) ((bottom() - listTop()) * ((bottom() - listTop()) / (double) (filtered.size() * ROW)));
            barHeight = Math.max(12, barHeight);
            int barY = listTop() + (int) ((bottom() - listTop() - barHeight) * (listScroll / max));
            graphics.fill(x + w + 1, barY, x + w + 4, barY + barHeight, 0x665AA9FF);
        }
    }

    private void renderTabs(GuiGraphics graphics, int mouseX, int mouseY) {
        String[] labels = tabLabels();
        for (int[] position : tabLayout()) {
            int i = position[2];
            int x = position[0];
            int y = position[1];
            boolean active = i == tab;
            boolean hovered = mouseX >= x && mouseX <= x + font.width(labels[i]) + 12 && mouseY >= y && mouseY <= y + 18;
            graphics.drawString(font, labels[i], x, y + 4, active ? WHITE : hovered ? TEXT : GRAY, false);
            if (active) graphics.fill(x, y + 17, x + font.width(labels[i]), y + 19, BLUE);
        }
    }

    private void renderContent(GuiGraphics graphics) {
        StatusReport report = current();
        if (report == null) return;
        List<Line> lines = lines(report);
        int visibleHeight = bottom() - contentTop();
        int max = Math.max(0, lines.size() * LINE - visibleHeight);
        detailMax = max;
        if (detailScroll > max) detailScroll = max;
        if (detailScroll < 0) detailScroll = 0;
        int start = (int) (detailScroll / LINE);
        int labelWidth = labelWidth();
        graphics.enableScissor(screenX(detailX()), screenY(contentTop()), screenX(viewWidth() - 8), screenY(bottom()));
        for (int i = start; i < lines.size(); i++) {
            int y = contentTop() + (i - start) * LINE;
            if (y > bottom()) break;
            Line line = lines.get(i);
            if (line.label() == null) {
                graphics.drawString(font, line.text(), detailX(), y, line.color(), false);
            } else {
                if (!line.label().isEmpty()) {
                    graphics.fill(detailX() - 4, y - 2, detailX() + detailWidth(), y + LINE - 2, 0x12FFFFFF);
                    graphics.drawString(font, font.plainSubstrByWidth(line.label(), labelWidth - 6), detailX(), y, GRAY, false);
                }
                graphics.drawString(font, line.text(), detailX() + labelWidth, y, line.color(), false);
            }
        }
        graphics.disableScissor();
    }

    private record Line(String label, String text, int color) {
    }

    private int labelWidth() {
        return Mth.clamp(detailWidth() * 2 / 5, 120, 180);
    }

    private List<Line> lines(StatusReport report) {
        List<Line> lines = new ArrayList<>();
        switch (tab) {
            case 0 -> overview(report, lines);
            case 1 -> problems(report, lines);
            case 2 -> mixins(report, lines);
            case 3 -> data(report, lines);
            case 4 -> registry(report, lines);
            case 5 -> jei(report, lines);
            default -> raw(report, lines);
        }
        return lines;
    }

    private String t(String key, Object... args) {
        return Component.translatable(key, args).getString();
    }

    private void section(List<Line> lines, String title) {
        lines.add(new Line(null, "", GRAY));
        lines.add(new Line(null, title, BLUE));
    }

    private void text(List<Line> lines, String text, int color) {
        if (text.isEmpty()) {
            lines.add(new Line(null, "", color));
            return;
        }
        for (String wrapped : wrapText(text, Math.max(40, detailWidth()))) lines.add(new Line(null, wrapped, color));
    }

    private void bullet(List<Line> lines, String text, int color) {
        List<String> wrapped = wrapText("• " + text, Math.max(40, detailWidth()));
        for (int i = 0; i < wrapped.size(); i++) {
            lines.add(new Line(null, i == 0 ? wrapped.get(i) : "  " + wrapped.get(i), color));
        }
    }

    private void row(List<Line> lines, String label, String value, int color) {
        int width = Math.max(40, detailWidth() - labelWidth());
        List<String> wrapped = wrapText(value, width);
        if (wrapped.isEmpty()) {
            lines.add(new Line(label, "", color));
            return;
        }
        for (int i = 0; i < wrapped.size(); i++) lines.add(new Line(i == 0 ? label : "", wrapped.get(i), color));
    }

    private void overview(StatusReport report, List<Line> lines) {
        section(lines, t("legacyconnector.status.overview.basic"));
        row(lines, t("legacyconnector.status.overview.name"), report.displayName(), WHITE);
        row(lines, "ID", report.modId(), TEXT);
        row(lines, t("legacyconnector.status.overview.version"), report.version(), TEXT);
        row(lines, t("legacyconnector.status.overview.type"), report.translated
                        ? t("legacyconnector.status.type.translated", report.sourceVersion)
                        : t("legacyconnector.status.type.native"),
                report.translated ? BLUE : GRAY);
        row(lines, t("legacyconnector.status.overview.file"), report.fileName, TEXT);
        int load = report.loadStatus();
        String loadText = report.unreadable ? t("legacyconnector.status.overview.load.unreadable")
                : load == 2 ? t("legacyconnector.status.overview.load.failed") : t("legacyconnector.status.overview.load.ok");
        row(lines, t("legacyconnector.status.overview.load"), loadText, load == 2 ? RED : GREEN);
        int feature = featureSeverity(report);
        String featureText = !report.translated ? t("legacyconnector.status.overview.features.na")
                : report.unreadable ? t("legacyconnector.status.overview.features.unknown")
                : feature == 2 ? t("legacyconnector.status.overview.features.damaged")
                : feature == 1 ? t("legacyconnector.status.overview.features.degraded")
                : t("legacyconnector.status.overview.features.complete");
        row(lines, t("legacyconnector.status.overview.features"), featureText,
                !report.translated ? GRAY : feature == 2 ? RED : feature == 1 ? AMBER : GREEN);
        List<StatusEvents.Event> live = eventsFor(report);
        int worst = 0;
        for (StatusEvents.Event event : live) worst = Math.max(worst, event.severity.rank);
        row(lines, t("legacyconnector.status.overview.events"), String.valueOf(live.size()),
                live.isEmpty() ? GREEN : worst >= 2 ? RED : AMBER);
        if (!report.translated) {
            section(lines, t("legacyconnector.status.overview.status"));
            text(lines, t("legacyconnector.status.overview.no_report"), GRAY);
            return;
        }
        section(lines, t("legacyconnector.status.overview.translation"));
        row(lines, t("legacyconnector.status.overview.classes"), String.valueOf(report.classes), TEXT);
        row(lines, t("legacyconnector.status.overview.softlinks"), String.valueOf(report.softLinked),
                report.softLinked > 0 ? AMBER : GREEN);
        row(lines, t("legacyconnector.status.overview.unresolved"), String.valueOf(report.unresolved),
                report.unresolved > 0 ? RED : GREEN);
        cache(report, lines);
        if (report.mods.size() > 1) {
            section(lines, t("legacyconnector.status.overview.mods"));
            for (StatusReport.ModEntry mod : report.mods) bullet(lines, mod.id() + "  " + mod.name() + "  " + mod.version(), GRAY);
        }
        if (!report.notes.isEmpty()) {
            section(lines, t("legacyconnector.status.overview.notes") + " (" + report.notes.size() + ")");
            text(lines, t("legacyconnector.status.overview.notes_hint"), GRAY);
            int shown = 0;
            for (String note : report.notes) {
                if (shown++ >= 10) break;
                bullet(lines, note, GRAY);
            }
            if (report.notes.size() > 10) {
                text(lines, t("legacyconnector.status.overview.more_notes", report.notes.size() - 10), GRAY);
            }
        }
    }

    private void problems(StatusReport report, List<Line> lines) {
        text(lines, t("legacyconnector.status.problems.legend"), GRAY);
        if (!report.translated) {
            text(lines, t("legacyconnector.status.problems.native_hint"), GRAY);
        } else {
            section(lines, t("legacyconnector.status.problems.summary"));
            row(lines, t("legacyconnector.status.problems.unresolved"), String.valueOf(report.unresolved),
                    report.unresolved > 0 ? RED : GREEN);
            row(lines, t("legacyconnector.status.problems.softlink"), String.valueOf(report.softLinked),
                    report.softLinked > 0 ? AMBER : GREEN);
            if (report.unresolved > 0) text(lines, t("legacyconnector.status.problems.report_hint"), GRAY);
            if (report.softLinked > 0) {
                section(lines, t("legacyconnector.status.problems.symbols"));
                text(lines, t("legacyconnector.status.problems.softlink_hint"), GRAY);
                int shown = 0;
                for (String symbol : report.softSymbols) {
                    if (shown++ >= 30) break;
                    bullet(lines, symbol, TEXT);
                }
                if (report.softSymbols.size() > 30) {
                    text(lines, t("legacyconnector.status.problems.more", report.softSymbols.size() - 30), GRAY);
                }
                if (!report.softMixinSymbols.isEmpty()) {
                    section(lines, t("legacyconnector.status.problems.mixin_symbols") + " (" + report.softMixinSymbols.size() + ")");
                    int mixinShown = 0;
                    for (String symbol : report.softMixinSymbols) {
                        if (mixinShown++ >= 20) break;
                        bullet(lines, symbol, GRAY);
                    }
                }
            }
            if (report.unresolved == 0 && report.softLinked == 0) {
                lines.add(new Line(null, "", GREEN));
                text(lines, "✔ " + t("legacyconnector.status.problems.none"), GREEN);
            }
        }
        List<StatusEvents.Event> mine = new ArrayList<>();
        List<StatusEvents.Event> layer = new ArrayList<>();
        for (StatusEvents.Event event : eventsFor(report)) {
            if (event.isLayerWide()) layer.add(event);
            else mine.add(event);
        }
        if (!mine.isEmpty()) {
            section(lines, t("legacyconnector.status.events") + " (" + mine.size() + ")");
            text(lines, t("legacyconnector.status.events.hint"), GRAY);
            appendEvents(lines, mine);
        }
        if (!layer.isEmpty()) {
            section(lines, t("legacyconnector.status.events.layer") + " (" + layer.size() + ")");
            appendEvents(lines, layer);
        }
    }

    private void mixins(StatusReport report, List<Line> lines) {
        if (!report.translated) {
            text(lines, t("legacyconnector.status.mixins.native_hint"), GRAY);
        } else {
            StatusReport.MixinInfo mixins = report.mixins;
            if (mixins == null) {
                text(lines, t("legacyconnector.status.mixins.no_data"), GRAY);
            } else if (!mixins.present()) {
                text(lines, t("legacyconnector.status.mixins.none"), GREEN);
            } else {
                section(lines, t("legacyconnector.status.mixins.summary"));
                row(lines, t("legacyconnector.status.mixins.classes"), String.valueOf(mixins.classes), TEXT);
                row(lines, t("legacyconnector.status.mixins.strings_moved"), String.valueOf(mixins.stringsMoved), TEXT);
                row(lines, t("legacyconnector.status.mixins.require_relaxed"), String.valueOf(mixins.requireRelaxed), TEXT);
                row(lines, t("legacyconnector.status.mixins.locals_failsoft"), String.valueOf(mixins.localsFailsoft),
                        mixins.localsFailsoft > 0 ? AMBER : TEXT);
                section(lines, t("legacyconnector.status.mixins.selectors"));
                row(lines, t("legacyconnector.status.mixins.exact"), String.valueOf(mixins.exact), GREEN);
                row(lines, t("legacyconnector.status.mixins.repaired"), String.valueOf(mixins.repaired),
                        mixins.repaired > 0 ? AMBER : TEXT);
                row(lines, t("legacyconnector.status.mixins.relocated"), String.valueOf(mixins.relocated),
                        mixins.relocated > 0 ? AMBER : TEXT);
                row(lines, t("legacyconnector.status.mixins.unproven"), String.valueOf(mixins.unproven),
                        mixins.unproven > 0 ? AMBER : TEXT);
                row(lines, t("legacyconnector.status.mixins.dropped"), String.valueOf(mixins.dropped),
                        mixins.dropped > 0 ? RED : GREEN);
                section(lines, t("legacyconnector.status.mixins.at"));
                row(lines, t("legacyconnector.status.mixins.at_exact"), String.valueOf(mixins.atExact), GREEN);
                row(lines, t("legacyconnector.status.mixins.at_repaired"), String.valueOf(mixins.atRepaired),
                        mixins.atRepaired > 0 ? AMBER : TEXT);
                row(lines, t("legacyconnector.status.mixins.at_dropped"), String.valueOf(mixins.atDropped),
                        mixins.atDropped > 0 ? RED : GREEN);
                section(lines, t("legacyconnector.status.mixins.members"));
                row(lines, t("legacyconnector.status.mixins.members_renamed"), String.valueOf(mixins.membersRenamed), TEXT);
                row(lines, t("legacyconnector.status.mixins.shadows_retargeted"), String.valueOf(mixins.shadowsRetargeted), TEXT);
                row(lines, t("legacyconnector.status.mixins.shadows_removed"), String.valueOf(mixins.shadowsRemoved),
                        mixins.shadowsRemoved > 0 ? AMBER : TEXT);
                if (!mixins.hooks.isEmpty()) {
                    section(lines, t("legacyconnector.status.mixins.hooks") + " (" + mixins.hooks.size() + ")");
                    text(lines, t("legacyconnector.status.mixins.hooks_hint"), GRAY);
                    int shown = 0;
                    for (String hook : mixins.hooks) {
                        if (shown++ >= 20) break;
                        bullet(lines, hook, TEXT);
                    }
                }
                if (!mixins.droppedTargets.isEmpty()) {
                    section(lines, t("legacyconnector.status.mixins.dropped_targets") + " (" + mixins.droppedTargets.size() + ")");
                    int shown = 0;
                    for (String target : mixins.droppedTargets) {
                        if (shown++ >= 30) break;
                        bullet(lines, target.replace('\t', ' '), RED);
                    }
                    if (mixins.droppedTargets.size() > 30) {
                        text(lines, t("legacyconnector.status.problems.more", mixins.droppedTargets.size() - 30), GRAY);
                    }
                }
                if (!mixins.droppedClasses.isEmpty()) {
                    section(lines, t("legacyconnector.status.mixins.dropped_classes") + " (" + mixins.droppedClasses.size() + ")");
                    int shown = 0;
                    for (String clazz : mixins.droppedClasses) {
                        if (shown++ >= 20) break;
                        bullet(lines, clazz.replace('/', '.'), RED);
                    }
                }
            }
        }
        List<StatusEvents.Event> live = new ArrayList<>();
        for (StatusEvents.Event event : eventsFor(report)) {
            if (event.code.startsWith("mixin") || event.code.startsWith("degraded:mixin")) live.add(event);
        }
        if (!live.isEmpty()) {
            section(lines, t("legacyconnector.status.events") + " (" + live.size() + ")");
            appendEvents(lines, live);
        }
    }

    private void appendEvents(List<Line> lines, List<StatusEvents.Event> events) {
        int shown = 0;
        for (StatusEvents.Event event : events) {
            if (shown++ >= 40) {
                text(lines, t("legacyconnector.status.problems.more", events.size() - 40), GRAY);
                break;
            }
            int color = switch (event.severity) {
                case FATAL, ERROR -> RED;
                case WARN -> AMBER;
                case INFO -> GRAY;
            };
            String label = event.severity.name() + " · " + event.code + (event.count > 1 ? " ×" + event.count : "");
            text(lines, label, color);
            bullet(lines, event.summary, TEXT);
            if (!event.detail.isEmpty()) bullet(lines, event.detail, GRAY);
        }
    }

    private List<StatusEvents.Event> eventsFor(StatusReport report) {
        List<StatusEvents.Event> out = new ArrayList<>();
        java.util.Set<String> ids = report.ids();
        for (StatusEvents.Event event : events) {
            if (event.isLayerWide() || ids.contains(event.mod)) out.add(event);
        }
        return out;
    }

    private String bytes(long size) {
        if (size <= 0) return "?";
        if (size < 1024) return size + " B";
        if (size < 1024 * 1024) return String.format(Locale.ROOT, "%.1f KB", size / 1024.0);
        return String.format(Locale.ROOT, "%.1f MB", size / (1024.0 * 1024.0));
    }

    private void cache(StatusReport report, List<Line> lines) {
        StatusReport.CacheInfo c = report.cache;
        if (c == null) return;
        section(lines, t("legacyconnector.status.overview.cache"));
        row(lines, t("legacyconnector.status.cache.file"), c.jarPath.toString(), TEXT);
        row(lines, t("legacyconnector.status.cache.size"), bytes(c.size), TEXT);
        if (c.sidecarPresent) {
            row(lines, t("legacyconnector.status.cache.digest"), c.digest == null ? "?" : c.digest, TEXT);
            if (c.translatedAt != null) row(lines, t("legacyconnector.status.cache.translated_at"), c.translatedAt, TEXT);
            if (c.translatorVersion != null) row(lines, t("legacyconnector.status.cache.translator"), c.translatorVersion, TEXT);
            if (c.stale) text(lines, t("legacyconnector.status.cache.stale"), RED);
        } else {
            text(lines, report.translated ? t("legacyconnector.status.cache.no_sidecar") : t("legacyconnector.status.cache.native"), GRAY);
        }
    }

    private void data(StatusReport report, List<Line> lines) {
        if (!report.translated) {
            text(lines, t("legacyconnector.status.data.native_hint"), GRAY);
            return;
        }
        section(lines, t("legacyconnector.status.data.title"));
        text(lines, t("legacyconnector.status.data.hint"), GRAY);
        if (report.data == null) {
            text(lines, t("legacyconnector.status.data.no_section"), GRAY);
        } else {
            row(lines, t("legacyconnector.status.data.total"), String.valueOf(report.data.total), TEXT);
            for (var e : report.data.counts.entrySet()) {
                row(lines, e.getKey(), String.valueOf(e.getValue()), TEXT);
            }
        }
        section(lines, t("legacyconnector.status.data.runtime_title"));
        text(lines, t("legacyconnector.status.data.runtime_hint"), GRAY);
        boolean any = false;
        for (String id : report.ids()) {
            java.util.Map<String, Long> counts = org.kylepitcock.legacyconnector.core.problems.LegacyProblems.counts(id);
            long total = 0;
            for (long value : counts.values()) total += value;
            if (total == 0) continue;
            any = true;
            text(lines, id + ":", WHITE);
            for (var e : counts.entrySet()) {
                if (e.getValue() == null || e.getValue() == 0) continue;
                row(lines, e.getKey(), String.valueOf(e.getValue()), AMBER);
                var kind = kind(e.getKey());
                if (kind != null) {
                    for (String subject : org.kylepitcock.legacyconnector.core.problems.LegacyProblems.subjects(id, kind, 4)) {
                        bullet(lines, subject, GRAY);
                    }
                }
            }
        }
        if (!any) text(lines, t("legacyconnector.status.data.runtime_none"), GRAY);
    }

    private static org.kylepitcock.legacyconnector.core.problems.LegacyProblems.Kind kind(String key) {
        for (var k : org.kylepitcock.legacyconnector.core.problems.LegacyProblems.Kind.values()) {
            if (k.key.equals(key)) return k;
        }
        return null;
    }

    private void registry(StatusReport report, List<Line> lines) {
        section(lines, t("legacyconnector.status.registry.title"));
        text(lines, t("legacyconnector.status.registry.hint"), GRAY);
        if (registryError != null) {
            text(lines, t("legacyconnector.status.registry.failed") + ": " + registryError, RED);
            return;
        }
        if (registryCounts == null) {
            text(lines, t("legacyconnector.status.registry.counting"), GRAY);
            return;
        }
        boolean any = false;
        for (String id : report.ids()) {
            RegistryProbe.Counts c = registryCounts.get(id);
            if (c == null) continue;
            any = true;
            text(lines, id + ":", WHITE);
            row(lines, t("legacyconnector.status.registry.blocks"), String.valueOf(c.blocks()), TEXT);
            row(lines, t("legacyconnector.status.registry.items"), String.valueOf(c.items()), TEXT);
            row(lines, t("legacyconnector.status.registry.entities"), String.valueOf(c.entities()), TEXT);
            row(lines, t("legacyconnector.status.registry.block_entities"), String.valueOf(c.blockEntities()), TEXT);
            row(lines, t("legacyconnector.status.registry.total"), String.valueOf(c.total()), TEXT);
        }
        if (!any) text(lines, t("legacyconnector.status.registry.none"), GRAY);
    }

    private void jei(StatusReport report, List<Line> lines) {
        section(lines, t("legacyconnector.status.jei.title"));
        if (!jeiInstalled()) {
            text(lines, t("legacyconnector.status.jei.missing"), GRAY);
            return;
        }
        if (!org.kylepitcock.legacyconnector.compat.jei.JeiProbe.present()) {
            text(lines, t("legacyconnector.status.jei.not_ready"), GRAY);
            return;
        }
        text(lines, t("legacyconnector.status.jei.hint"), GRAY);
        java.util.Map<String, Integer> counts = org.kylepitcock.legacyconnector.compat.jei.JeiProbe.counts();
        if (counts.isEmpty()) {
            text(lines, t("legacyconnector.status.jei.empty"), GRAY);
            return;
        }
        int total = 0;
        for (int value : counts.values()) total += value;
        row(lines, t("legacyconnector.status.jei.total"), String.valueOf(total), TEXT);
        int shown = 0;
        for (var e : counts.entrySet()) {
            if (shown++ >= 40) {
                text(lines, t("legacyconnector.status.problems.more", counts.size() - 40), GRAY);
                break;
            }
            row(lines, e.getKey(), String.valueOf(e.getValue()), report.ids().contains(e.getKey()) ? TEXT : GRAY);
        }
    }

    private static boolean jeiInstalled() {
        try {
            var list = net.neoforged.fml.ModList.get();
            return list != null && list.getModContainerById("jei").isPresent();
        } catch (RuntimeException | LinkageError e) {
            return false;
        }
    }

    private void copySelected() {
        StatusReport report = current();
        if (report == null) return;
        String text = report.translated && !report.rawJson.isEmpty()
                ? report.rawJson : report.displayName() + " (" + report.modId() + ") " + report.version();
        try {
            Minecraft.getInstance().keyboardHandler.setClipboard(text);
            copiedUntil = System.currentTimeMillis() + 2000;
        } catch (RuntimeException ignored) {
        }
    }

    private void raw(StatusReport report, List<Line> lines) {
        if (!report.translated || report.rawJson.isEmpty()) {
            text(lines, t("legacyconnector.status.raw.empty"), GRAY);
            return;
        }
        text(lines, t("legacyconnector.status.raw.hint"), GRAY);
        lines.add(new Line(null, "", GRAY));
        for (String row : report.rawJson.split("\n", -1)) text(lines, row, GRAY);
    }

    private List<String> wrapText(String text, int width) {
        List<String> out = new ArrayList<>();
        for (String paragraph : text.split("\\n", -1)) {
            if (paragraph.isEmpty()) {
                out.add("");
                continue;
            }
            StringBuilder current = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String candidate = current.isEmpty() ? word : current + " " + word;
                if (font.width(candidate) <= width) {
                    current = new StringBuilder(candidate);
                    continue;
                }
                if (current.length() > 0) {
                    out.add(current.toString());
                    current.setLength(0);
                }
                if (font.width(word) <= width) {
                    current = new StringBuilder(word);
                    continue;
                }
                // A single token longer than the column (a symbol, a file name): split it by characters.
                StringBuilder chunk = new StringBuilder();
                for (int i = 0; i < word.length(); i++) {
                    char c = word.charAt(i);
                    if (font.width(chunk.toString() + c) > width && chunk.length() > 0) {
                        out.add(chunk.toString());
                        chunk.setLength(0);
                    }
                    chunk.append(c);
                }
                if (chunk.length() > 0) out.add(chunk.toString());
            }
            if (current.length() > 0) out.add(current.toString());
        }
        return out;
    }

    private double maxListScroll() {
        return Math.max(0, filtered.size() * ROW - (bottom() - listTop()));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double vx = mouseX / zoom;
        double vy = mouseY / zoom;
        if (super.mouseClicked(vx, vy, button)) return true;
        if (button != 0) return false;
        int[] rebind = rebindRect();
        if (rebind != null && vx >= rebind[0] && vx <= rebind[0] + rebind[2]
                && vy >= rebind[1] && vy <= rebind[1] + rebind[3]) {
            StatusUi.rebindToAlt();
            conflict = null;
            reboundNotice = true;
            return true;
        }
        if (vy >= chipsTop() && vy <= chipsTop() + 16) {
            int[] starts = chipStarts();
            String[] labels = chipLabels();
            for (int i = 0; i < starts.length; i++) {
                if (vx >= starts[i] && vx <= starts[i] + font.width(labels[i]) + 12) {
                    typeFilter = i;
                    applyFilter();
                    detailScroll = 0;
                    return true;
                }
            }
        }
        if (vx >= listX() && vx <= listX() + listWidth() && vy >= listTop() && vy <= bottom()) {
            int index = (int) ((vy - listTop() + listScroll) / ROW);
            if (index >= 0 && index < filtered.size()) {
                selected = index;
                detailScroll = 0;
                return true;
            }
        }
        String[] tabLabels = tabLabels();
        for (int[] position : tabLayout()) {
            int i = position[2];
            if (vx >= position[0] && vx <= position[0] + font.width(tabLabels[i]) + 12
                    && vy >= position[1] && vy <= position[1] + 18) {
                tab = i;
                detailScroll = 0;
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double vx = mouseX / zoom;
        double vy = mouseY / zoom;
        if (vx >= listX() && vx <= listX() + listWidth() && vy >= listTop() && vy <= bottom()) {
            listScroll = Mth.clamp(listScroll - scrollY * ROW * 2, 0, maxListScroll());
            return true;
        }
        detailScroll = Mth.clamp(detailScroll - scrollY * 18, 0, detailMax);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        return super.mouseReleased(mouseX / zoom, mouseY / zoom, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        return super.mouseDragged(mouseX / zoom, mouseY / zoom, button, dragX / zoom, dragY / zoom);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && search != null && search.isFocused() && !search.getValue().isEmpty()) {
            search.setValue("");
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_F5) {
            refresh();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_C && hasControlDown()) {
            copySelected();
            return true;
        }
        if (search != null && !search.isFocused() && (keyCode == GLFW.GLFW_KEY_MINUS || keyCode == GLFW.GLFW_KEY_EQUAL)) {
            zoom = Mth.clamp(zoom + (keyCode == GLFW.GLFW_KEY_EQUAL ? 0.05f : -0.05f), 0.5f, 1.5f);
            try {
                LegacyConfig.save(Map.of("ui.scale", String.format(Locale.ROOT, "%.2f", zoom)));
            } catch (java.io.IOException | RuntimeException ignored) {
            }
            zoomNoticeUntil = System.currentTimeMillis() + 2000;
            placeSearch();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
