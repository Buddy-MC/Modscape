package org.kylepitcock.legacyconnector.v1_20_1.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

/**
 * The mod status screen (M): a list of loaded mods on the left and Overview / Problems / Raw report for the selected mod on the right.
 * Static milestone 1: everything comes from the loader's per-jar report; runtime events, registries, JEI and assets follow later.
 * The screen never edits anything and contains no per-mod branch.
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
    private EditBox search;
    private boolean loading = true;
    private String loadError;
    private String conflict;
    private int selected;
    private int tab;
    /** 0 = translated only (default), 1 = native only, 2 = all. */
    private int typeFilter;
    private double listScroll;
    private double detailScroll;
    private int detailMax;

    public LegacyStatusScreen() {
        super(Component.translatable("legacyconnector.status.title"));
        StatusReportIndex.loadAsync().whenComplete((list, error) -> Minecraft.getInstance().execute(() -> {
            loading = false;
            if (error != null) {
                loadError = error.getClass().getSimpleName() + ": " + String.valueOf(error.getMessage());
            } else {
                reports.addAll(list);
                applyFilter();
            }
            if (search != null) search.setFocused(false);
        }));
    }

    @Override
    protected void init() {
        search = new EditBox(font, Math.max(120, width - 224), 14, 210, 18,
                Component.translatable("legacyconnector.status.search"));
        search.setMaxLength(80);
        search.setResponder(value -> applyFilter());
        addRenderableWidget(search);
        conflict = StatusUi.keyConflict();
        applyFilter();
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
        if (loadError != null) y += 18;
        return y;
    }

    private int listX() {
        return 12;
    }

    private int listWidth() {
        return Mth.clamp(width / 3, 180, 300);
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
        return width - 14 - detailX();
    }

    private int tabsTop() {
        return headerBottom() + 4;
    }

    private int contentTop() {
        return tabsTop() + 24;
    }

    private int bottom() {
        return height - 18;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Screen.render() would blur the world AFTER our content when called at the end; draw the background (and its blur) first.
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, 0xF20A0F15);
        graphics.drawString(font, title.getString(), 16, 12, WHITE, false);
        graphics.drawString(font, loading ? "…" : Component.translatable("legacyconnector.status.header",
                net.minecraft.SharedConstants.getCurrentVersion().getName(), filtered.size(), reports.size()).getString(),
                16, 26, GRAY, false);
        if (conflict != null) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.keyconflict", conflict).getString(),
                    16, 44, AMBER, false);
        }
        if (loadError != null) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.problems.readerror") + ": " + loadError,
                    16, 44 + (conflict != null ? 18 : 0), RED, false);
        }

        renderChips(graphics, mouseX, mouseY);
        graphics.fill(listX() - 4, listTop() - 4, listX() + listWidth() + 4, bottom(), PANEL);
        renderList(graphics, mouseX, mouseY);
        renderTabs(graphics, mouseX, mouseY);

        if (loading) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.loading").getString(),
                    detailX(), contentTop(), GRAY, false);
        } else if (filtered.isEmpty()) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.empty").getString(),
                    detailX(), contentTop(), GRAY, false);
        } else {
            renderContent(graphics);
        }

        graphics.drawString(font, Component.translatable("legacyconnector.status.footer").getString(),
                16, height - 13, GRAY, false);
        for (net.minecraft.client.gui.components.Renderable renderable : renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
        if (search != null && !search.isFocused() && search.getValue().isEmpty()) {
            graphics.drawString(font, Component.translatable("legacyconnector.status.search").getString(),
                    search.getX() + 6, search.getY() + 5, GRAY, false);
        }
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

    private void renderList(GuiGraphics graphics, int mouseX, int mouseY) {
        int x = listX();
        int w = listWidth();
        graphics.enableScissor(x, listTop(), x + w + 6, bottom());
        for (int i = 0; i < filtered.size(); i++) {
            int y = (int) (listTop() + i * ROW - listScroll);
            if (y + ROW < listTop() || y > bottom()) continue;
            StatusReport report = filtered.get(i);
            boolean selectedRow = i == selected;
            boolean hovered = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + ROW - 2;
            if (selectedRow) graphics.fill(x, y, x + w, y + ROW - 2, 0x553B82F6);
            else if (hovered) graphics.fill(x, y, x + w, y + ROW - 2, 0x22FFFFFF);
            int dot = report.severity() == 2 ? RED : report.severity() == 1 ? AMBER : GREEN;
            graphics.fill(x + 6, y + 8, x + 10, y + 12, dot);
            String label = report.displayName() + "  " + report.modId();
            String text = font.plainSubstrByWidth(label, w - 34);
            graphics.drawString(font, text, x + 15, y + 7, selectedRow ? WHITE : TEXT, false);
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

    private int[] tabStarts() {
        String[] labels = {Component.translatable("legacyconnector.status.tab.overview").getString(),
                Component.translatable("legacyconnector.status.tab.problems").getString(),
                Component.translatable("legacyconnector.status.tab.raw").getString()};
        int[] starts = new int[labels.length];
        int x = detailX();
        for (int i = 0; i < labels.length; i++) {
            starts[i] = x;
            x += font.width(labels[i]) + 22;
        }
        return starts;
    }

    private void renderTabs(GuiGraphics graphics, int mouseX, int mouseY) {
        String[] labels = {Component.translatable("legacyconnector.status.tab.overview").getString(),
                Component.translatable("legacyconnector.status.tab.problems").getString(),
                Component.translatable("legacyconnector.status.tab.raw").getString()};
        int[] starts = tabStarts();
        for (int i = 0; i < labels.length; i++) {
            boolean active = i == tab;
            boolean hovered = mouseX >= starts[i] && mouseX <= starts[i] + font.width(labels[i]) + 12
                    && mouseY >= tabsTop() && mouseY <= tabsTop() + 18;
            graphics.drawString(font, labels[i], starts[i], tabsTop() + 4, active ? WHITE : hovered ? TEXT : GRAY, false);
            if (active) graphics.fill(starts[i], tabsTop() + 17, starts[i] + font.width(labels[i]), tabsTop() + 19, BLUE);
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
        graphics.enableScissor(detailX(), contentTop(), width - 8, bottom());
        for (int i = start; i < lines.size(); i++) {
            int y = contentTop() + (i - start) * LINE;
            if (y > bottom()) break;
            Line line = lines.get(i);
            if (line.label() == null) {
                graphics.drawString(font, line.text(), detailX(), y, line.color(), false);
            } else {
                if (!line.label().isEmpty()) {
                    graphics.fill(detailX() - 4, y - 2, detailX() + detailWidth(), y + LINE - 2, 0x12FFFFFF);
                    graphics.drawString(font, line.label(), detailX(), y, GRAY, false);
                }
                graphics.drawString(font, line.text(), detailX() + labelWidth, y, line.color(), false);
            }
        }
        graphics.disableScissor();
    }

    private record Line(String label, String text, int color) {
    }

    private int labelWidth() {
        return Mth.clamp(detailWidth() / 4, 76, 110);
    }

    private List<Line> lines(StatusReport report) {
        List<Line> lines = new ArrayList<>();
        switch (tab) {
            case 0 -> overview(report, lines);
            case 1 -> problems(report, lines);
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
        if (!report.translated) {
            text(lines, t("legacyconnector.status.problems.native_hint"), GRAY);
            return;
        }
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
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        if (button != 0) return false;
        if (mouseY >= chipsTop() && mouseY <= chipsTop() + 16) {
            int[] starts = chipStarts();
            String[] labels = chipLabels();
            for (int i = 0; i < starts.length; i++) {
                if (mouseX >= starts[i] && mouseX <= starts[i] + font.width(labels[i]) + 12) {
                    typeFilter = i;
                    applyFilter();
                    detailScroll = 0;
                    return true;
                }
            }
        }
        if (mouseX >= listX() && mouseX <= listX() + listWidth() && mouseY >= listTop() && mouseY <= bottom()) {
            int index = (int) ((mouseY - listTop() + listScroll) / ROW);
            if (index >= 0 && index < filtered.size()) {
                selected = index;
                detailScroll = 0;
                return true;
            }
        }
        if (mouseY >= tabsTop() && mouseY <= tabsTop() + 18) {
            int[] starts = tabStarts();
            String[] labels = {Component.translatable("legacyconnector.status.tab.overview").getString(),
                    Component.translatable("legacyconnector.status.tab.problems").getString(),
                    Component.translatable("legacyconnector.status.tab.raw").getString()};
            for (int i = 0; i < starts.length; i++) {
                if (mouseX >= starts[i] && mouseX <= starts[i] + font.width(labels[i]) + 12) {
                    tab = i;
                    detailScroll = 0;
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX >= listX() && mouseX <= listX() + listWidth() && mouseY >= listTop() && mouseY <= bottom()) {
            listScroll = Mth.clamp(listScroll - scrollY * ROW * 2, 0, maxListScroll());
            return true;
        }
        detailScroll = Mth.clamp(detailScroll - scrollY * 18, 0, detailMax);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && search != null && search.isFocused() && !search.getValue().isEmpty()) {
            search.setValue("");
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
