package me.m0dii.modules.packets;

import me.m0dii.gui.theme.Notices;
import me.m0dii.gui.local.ToolbarFlow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Browses {@link PacketInspectorModule#LOG}: filter, direction toggles, noisy-packet toggle, pause, details, copy.
 * Lives in the Workbench "Packets" tab and draws inside the region it is given.
 */
public final class PacketInspectorPanel {
    private static final int ROW_H = 11;
    private static final int STATS_W = 210;

    /** What the right-hand panel shows. */
    private enum Panel { STATS, RULES, FILES }

    /** One line of the detail pane: a field, or a line of plain text when the packet has no fields. */
    private record DetailLine(int depth, String name, String value) {
    }

    /** Edited copies of outgoing packets by log id; sent instead of the original. */
    private static final Map<Long, Object> DRAFTS = new HashMap<>();
    private static final Map<Long, List<PacketLog.Field>> DRAFT_FIELDS = new HashMap<>();
    private static Panel panel = Panel.STATS;
    private static boolean showIn = true;
    private static boolean showOut = true;
    private static boolean hideNoisy = true;
    private static String filter = "";
    /** A saved capture being browsed instead of the live log; null for live. */
    private static PacketLog offlineLog;
    private static String offlineName;

    /** Browse a saved capture the next time the panel is built; {@code null} goes back to live. */
    public static void setOffline(PacketLog log, String name) {
        offlineLog = log;
        offlineName = log == null ? null : name;
    }

    private final Font font;
    private final int x0;
    private final int y0;
    private final int x1;
    private final int y1;
    private final Consumer<AbstractWidget> add;
    private final Consumer<GuiEventListener> focus;
    private final PacketLog log;
    private final String captureName;

    private int listTop;
    private ToolbarFlow flow;
    private int detailH = 90;
    private EditBox editBox;
    private Button applyButton;
    private Button revertButton;
    private Button sendButton;
    private Button dropButton;
    private Button breakButton;
    private Button saveButton;
    private Button rulesButton;
    private Button filesButton;
    private EditBox filterBox;
    private Button recordButton;
    private Button inButton;
    private Button outButton;
    private Button noisyButton;
    private Button pauseButton;
    private Button pinButton;
    private Button statsButton;
    private String selectedField;
    private int detailScroll;
    private long seenBreak = -1;
    private List<String> captureFiles = List.of();
    private final SimpleDateFormat timeFormat = new SimpleDateFormat("HH:mm:ss.SSS");
    private String status = "";
    private boolean paused;
    private List<PacketLog.Entry> rows = List.of();
    private long selectedId = -1;
    private int scroll;
    private int refreshTicker;

    /**
     * @param add   registers a widget with the host screen
     * @param focus gives a widget keyboard focus on the host screen
     */
    public PacketInspectorPanel(Font font, int x0, int y0, int x1, int y1,
                                Consumer<AbstractWidget> add, Consumer<GuiEventListener> focus) {
        this.font = font;
        this.x0 = x0;
        this.y0 = y0;
        this.x1 = x1;
        this.y1 = y1;
        this.add = add;
        this.focus = focus;
        this.log = offlineLog != null ? offlineLog : PacketInspectorModule.LOG;
        this.captureName = offlineLog != null ? offlineName : null;
        init();
    }

    private boolean offline() {
        return captureName != null;
    }

    /** The side panel needs room; on a narrow window it stays hidden so the list keeps its width. */
    private boolean panelOpen() {
        return panel != null && x1 - x0 >= STATS_W + 260;
    }

    private void init() {
        int width = x1 - x0;
        detailH = Math.clamp(Math.round((y1 - y0) * 0.4f), 80, 240);
        flow = new ToolbarFlow(x0, x1, y0 + 14, 18, 4);
        int filterW = width;
        filterBox = new EditBox(this.font, x0, y0 + 14, filterW, 18, Component.literal("Filter"));
        flow.place(filterBox, filterW);
        filterBox.setMaxLength(120);
        String hint = "Filter: words, -word excludes, field:value, phase:config, dir:out";
        filterBox.setHint(Component.literal(this.font.width(hint) < filterW - 8 ? hint : "Filter"));
        filterBox.setValue(filter);
        add.accept(filterBox);
        if (offline()) {
            toolbarButton("◀ Live", "", () -> {
                setOffline(null, null);
                PacketInspectorModule.openScreen(Minecraft.getInstance());
            });
        }
        recordButton = toolbarButton("● Recording", "○ Stopped", () -> PacketInspectorModule.INSTANCE.toggleEnabled());
        inButton = toolbarButton("✔ In", "  In", () -> showIn = !showIn);
        outButton = toolbarButton("✔ Out", "  Out", () -> showOut = !showOut);
        noisyButton = toolbarButton("Noisy: hidden", "Noisy: shown", () -> hideNoisy = !hideNoisy);
        pauseButton = toolbarButton("Resume", "Pause", () -> paused = !paused);
        toolbarButton("Clear", "", () -> {
            if (!offline()) {
                PacketInspectorModule.LOG.clear();
                selectedId = -1;
            }
        });
        toolbarButton("Copy", "", this::copySelected);
        pinButton = toolbarButton("Unpin", "Pin", this::togglePin);
        toolbarButton("Export", "", () -> status = PacketInspectorModule.export());
        saveButton = toolbarButton("Save", "", () -> status = PacketInspectorModule.saveCapture());
        filesButton = toolbarButton("Open", "", () -> togglePanel(Panel.FILES));
        sendButton = toolbarButton("Send", "", this::sendSelected);
        dropButton = toolbarButton("Drop type", "Undrop type", () -> toggleRule(PacketRules.Action.DROP));
        breakButton = toolbarButton("Break on type", "Clear break", () -> toggleRule(PacketRules.Action.BREAK));
        rulesButton = toolbarButton("Rules", "", () -> togglePanel(Panel.RULES));
        statsButton = toolbarButton("Stats", "✔ Stats", () -> togglePanel(Panel.STATS));
        // The list starts under the last toolbar row, which is lower on a narrow window.
        listTop = flow.bottom() + 14;

        editBox = new EditBox(this.font, x0 + 2, y1 - 20, Math.max(80, width - 200), 18, Component.literal("Value"));
        editBox.setMaxLength(200);
        add.accept(editBox);
        applyButton = Button.builder(Component.literal("Apply"), b -> applyEdit())
                .bounds(x1 - 186, y1 - 20, 56, 18).build();
        revertButton = Button.builder(Component.literal("Revert"), b -> revertEdit())
                .bounds(x1 - 126, y1 - 20, 56, 18).build();
        add.accept(applyButton);
        add.accept(revertButton);
        updateLabels();
        refresh();
    }

    /** A toolbar button as wide as the longer of its two labels. */
    private Button toolbarButton(String label, String alternate, Runnable action) {
        int width = Math.max(this.font.width(label), this.font.width(alternate)) + 14;
        Button button = Button.builder(Component.literal(label), b -> {
            action.run();
            updateLabels();
            refresh();
        }).bounds(0, 0, width, 18).build();
        add.accept(flow.place(button, width));
        return button;
    }

    private void togglePanel(Panel target) {
        panel = panel == target ? null : target;
        if (panel == Panel.FILES) {
            captureFiles = PacketCapture.list(PacketInspectorModule.captureDir());
        }
    }

    private void updateLabels() {
        boolean live = !offline();
        recordButton.active = live;
        recordButton.setMessage(Component.literal(offline() ? "Capture" : log.isRecording() ? "● Recording" : "○ Stopped"));
        inButton.setMessage(Component.literal((showIn ? "✔ " : "  ") + "In"));
        outButton.setMessage(Component.literal((showOut ? "✔ " : "  ") + "Out"));
        noisyButton.setMessage(Component.literal(hideNoisy ? "Noisy: hidden" : "Noisy: shown"));
        pauseButton.active = live;
        pauseButton.setMessage(Component.literal(paused ? "Resume" : "Pause"));
        pinButton.active = live;
        pinButton.setMessage(Component.literal(log.pinned() == null ? "Pin" : "Unpin"));
        saveButton.active = live;
        statsButton.setMessage(Component.literal((panel == Panel.STATS ? "✔ " : "  ") + "Stats"));
        rulesButton.setMessage(Component.literal((panel == Panel.RULES ? "✔ " : "  ") + "Rules"
                + (PacketInspectorModule.RULES.isEmpty() ? "" : " " + PacketInspectorModule.RULES.all().size())));
        filesButton.setMessage(Component.literal((panel == Panel.FILES ? "✔ " : "  ") + "Open"));

        PacketLog.Entry entry = selected();
        sendButton.active = entry != null && entry.direction() == PacketLog.Direction.OUT
                && PacketInspectorModule.retained(entry.id()) != null && !offline();
        dropButton.active = entry != null;
        breakButton.active = entry != null;
        if (entry != null) {
            dropButton.setMessage(Component.literal(findRule(entry, PacketRules.Action.DROP) != null ? "Undrop type" : "Drop type"));
            breakButton.setMessage(Component.literal(findRule(entry, PacketRules.Action.BREAK) != null ? "Clear break" : "Break on type"));
        }
        boolean editing = canEdit(entry) && selectedField != null;
        editBox.visible = editing;
        editBox.active = editing;
        applyButton.visible = editing;
        applyButton.active = editing;
        revertButton.visible = editing && entry != null && DRAFTS.containsKey(entry.id());
        revertButton.active = revertButton.visible;
    }

    // ---- rules, send and edit -----------------------------------------------------------------------------------

    private PacketRules.Rule findRule(PacketLog.Entry entry, PacketRules.Action action) {
        PacketRules.Side side = entry.direction() == PacketLog.Direction.IN ? PacketRules.Side.IN : PacketRules.Side.OUT;
        for (PacketRules.Rule rule : PacketInspectorModule.RULES.all()) {
            if (rule.action == action && rule.side == side && rule.text.isBlank() && rule.packet.equals(entry.name())) {
                return rule;
            }
        }
        return null;
    }

    /** Adds a rule for the selected packet's type and direction, or removes it when it already exists. */
    private void toggleRule(PacketRules.Action action) {
        PacketLog.Entry entry = selected();
        if (entry == null) {
            return;
        }
        PacketRules.Rule existing = findRule(entry, action);
        if (existing != null) {
            PacketInspectorModule.RULES.remove(PacketInspectorModule.RULES.all().indexOf(existing));
            status = "Removed the rule for " + entry.name() + ".";
        } else {
            PacketRules.Side side = entry.direction() == PacketLog.Direction.IN ? PacketRules.Side.IN : PacketRules.Side.OUT;
            PacketInspectorModule.RULES.add(action, side, entry.name(), "");
            status = action == PacketRules.Action.DROP
                    ? "Dropping " + entry.name() + " from now on (play phase only)."
                    : "Recording stops when " + entry.name() + " next appears. Start recording first.";
        }
        PacketInspectorModule.saveRules();
    }

    private boolean canEdit(PacketLog.Entry entry) {
        return entry != null && !offline() && entry.direction() == PacketLog.Direction.OUT
                && !PacketEdit.editable(currentPacket(entry)).isEmpty();
    }

    private Object currentPacket(PacketLog.Entry entry) {
        Object draft = DRAFTS.get(entry.id());
        return draft != null ? draft : PacketInspectorModule.retained(entry.id());
    }

    private void sendSelected() {
        PacketLog.Entry entry = selected();
        if (entry == null || !(currentPacket(entry) instanceof Packet<?> packet)) {
            status = "That packet is no longer remembered. Only recent outgoing packets can be sent again.";
            return;
        }
        status = PacketInspectorModule.send(packet) + (DRAFTS.containsKey(entry.id()) ? " (edited)" : "");
    }

    private void applyEdit() {
        PacketLog.Entry entry = selected();
        if (entry == null || selectedField == null || currentPacket(entry) == null) {
            return;
        }
        try {
            Object next = PacketEdit.with(currentPacket(entry), selectedField, editBox.getValue());
            DRAFTS.put(entry.id(), next);
            DRAFT_FIELDS.put(entry.id(), next instanceof Packet<?> packet ? PacketFields.of(packet) : List.of());
            if (DRAFTS.size() > 64) {
                Long oldest = DRAFTS.keySet().iterator().next();
                DRAFTS.remove(oldest);
                DRAFT_FIELDS.remove(oldest);
            }
            status = "Changed " + selectedField + ". Press Send to send the edited packet.";
        } catch (IllegalArgumentException e) {
            status = e.getMessage();
        }
    }

    private void revertEdit() {
        PacketLog.Entry entry = selected();
        if (entry != null) {
            DRAFTS.remove(entry.id());
            DRAFT_FIELDS.remove(entry.id());
            status = "Back to the captured packet.";
        }
    }

    private int listRight() {
        return panelOpen() ? x1 - STATS_W - 6 : x1;
    }

    private void togglePin() {
        if (log.pinned() != null) {
            log.pin(null);
            status = "Unpinned.";
            return;
        }
        PacketLog.Entry entry = selected();
        if (entry == null) {
            status = "Select a packet, then Pin to graph how often it arrives.";
            return;
        }
        log.pin(entry.name());
        panel = Panel.STATS;
        status = "Graphing " + entry.name() + " per second.";
    }

    private void refresh() {
        filter = filterBox == null ? filter : filterBox.getValue();
        rows = log.snapshot(filter, showIn, showOut, hideNoisy);
        scroll = Math.clamp(scroll, 0, Math.max(0, rows.size() - visibleRows()));
    }

    private int detailTop() {
        return y1 - detailH;
    }

    private int listBottom() {
        return detailTop() - 4;
    }

    private int visibleRows() {
        return Math.max(1, (listBottom() - listTop) / ROW_H);
    }

    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        if (!paused && ++refreshTicker % 10 == 0 || !filter.equals(filterBox.getValue())) {
            refresh();
        }
        // A breakpoint rule stopped recording at a packet: jump to it.
        if (!offline() && log.breakId() > 0 && log.breakId() != seenBreak) {
            seenBreak = log.breakId();
            selectedId = seenBreak;
            paused = true;
            selectedField = null;
            status = "Breakpoint hit. Recording is stopped; the packets before it are kept.";
            refresh();
            for (int i = 0; i < rows.size(); i++) {
                if (rows.get(i).id() == selectedId) {
                    scroll = Math.clamp(i - visibleRows() / 2, 0, Math.max(0, rows.size() - visibleRows()));
                    break;
                }
            }
        }
        updateLabels();
        String title = offline() ? "Packet Capture: " + captureName : "Packet Inspector";
        context.text(this.font, title + "  ·  " + rows.size() + " shown", x0, y0, 0xFFFFFFFF, false);
        if (!offline() && !log.isRecording() && rows.isEmpty()) {
            context.text(this.font, "Not recording. Press '○ Stopped' to start.", x0 + 2, listTop, 0xFFAAAAAA, false);
        }

        int listBottom = listBottom();
        int rowsVisible = visibleRows();
        for (int i = 0; i < rowsVisible && scroll + i < rows.size(); i++) {
            PacketLog.Entry entry = rows.get(scroll + i);
            int y = listTop + i * ROW_H;
            boolean hover = mouseY >= y && mouseY < y + ROW_H && mouseX >= x0 && mouseX < listRight() && y < listBottom;
            if (entry.id() == selectedId) {
                context.fill(x0, y - 1, listRight(), y + ROW_H - 1, 0xFF2F5C8E);
            } else if (hover) {
                context.fill(x0, y - 1, listRight(), y + ROW_H - 1, 0x40FFFFFF);
            }
            int color = entry.direction() == PacketLog.Direction.IN ? 0xFF8FD3FF : 0xFFFFC27A;
            String phase = entry.phase().equals("play") ? "" : " [" + entry.phase() + "]";
            String bytes = log.sizeOf(entry.id()) >= 0 ? PacketTraffic.bytes(log.sizeOf(entry.id())) : null;
            int bytesW = bytes == null ? 0 : this.font.width(bytes) + 8;
            String line = timeFormat.format(new Date(entry.timeMs())) + "  " + entry.direction().label + "  " + entry.name() + phase;
            String shownLine = this.font.plainSubstrByWidth(line, listRight() - x0 - 6 - bytesW);
            context.text(this.font, shownLine, x0 + 2, y, color, false);
            // The gap to the next older packet shown, so bursts and stalls stand out; only when there is room.
            if (scroll + i + 1 < rows.size()) {
                String gap = gapText(entry.timeMs() - rows.get(scroll + i + 1).timeMs());
                int gapX = x0 + 2 + this.font.width(shownLine) + 8;
                if (shownLine.length() == line.length() && gapX + this.font.width(gap) < listRight() - 4 - bytesW) {
                    context.text(this.font, gap, gapX, y, 0xFF6F7886, false);
                }
            }
            if (bytes != null) {
                context.text(this.font, bytes, listRight() - 4 - this.font.width(bytes), y, 0xFF9AA4B2, false);
            }
        }

        renderDetails(context, detailTop());
        if (panelOpen()) {
            renderPanel(context, listBottom);
        }
        if (!status.isEmpty()) {
            String shown = this.font.plainSubstrByWidth(status, x1 - x0 - 4);
            context.text(this.font, shown, x0 + 2, listTop - 10, 0xFFB0D0FF, false);
        }
    }

    private static String gapText(long ms) {
        if (ms < 1000) {
            return "+" + ms + "ms";
        }
        return String.format(java.util.Locale.ROOT, "+%.1fs", ms / 1000.0);
    }

    /** The fields to show for an entry: the edited copy's when it has one. */
    private List<PacketLog.Field> fieldsOf(PacketLog.Entry entry) {
        List<PacketLog.Field> draft = DRAFT_FIELDS.get(entry.id());
        return draft != null ? draft : entry.fields();
    }

    private List<DetailLine> detailLines(PacketLog.Entry entry, int width) {
        List<DetailLine> lines = new ArrayList<>();
        List<PacketLog.Field> fields = fieldsOf(entry);
        if (fields.isEmpty()) {
            for (String text : wrap(entry.details(), width)) {
                lines.add(new DetailLine(0, "", text));
            }
        } else {
            for (PacketLog.Field field : fields) {
                lines.add(new DetailLine(field.depth(), field.name(), field.value()));
            }
        }
        return lines;
    }

    private void renderDetails(GuiGraphicsExtractor context, int top) {
        // On a very short window there is no room left under the toolbar.
        if (top < listTop) {
            return;
        }
        int textW = x1 - x0 - 8;
        context.fill(x0, top, x1, y1, 0xAA151515);
        PacketLog.Entry entry = selected();
        if (entry == null) {
            context.text(this.font, "Click a packet to see its fields.", x0 + 4, top + 4, 0xFF888888, false);
            return;
        }
        int size = log.sizeOf(entry.id());
        long gapAny = log.gapBefore(entry.id());
        long gapSame = log.gapBeforeSameType(entry.id());
        boolean edited = DRAFTS.containsKey(entry.id());
        String header = entry.name() + "  ·  " + entry.phase() + "  ·  " + entry.direction().label
                + (size >= 0 ? "  ·  " + PacketTraffic.bytes(size) : "")
                + (gapAny >= 0 ? "  ·  " + gapText(gapAny) + " since previous" : "")
                + (gapSame >= 0 ? ", " + gapText(gapSame) + " since last of this type" : "");
        context.text(this.font, this.font.plainSubstrByWidth(header, textW), x0 + 4, top + 4, edited ? 0xFFFFD66B : 0xFFFFFFFF, false);
        if (edited) {
            context.text(this.font, "edited copy: Send sends this version", x0 + 4, top + 14, 0xFFFFD66B, false);
        }

        boolean editing = editBox.visible;
        int bodyTop = top + (edited ? 26 : 16);
        int bodyBottom = y1 - 2 - (editing ? 22 : 0);
        int rowsFit = Math.max(1, (bodyBottom - bodyTop) / 10);
        List<DetailLine> lines = detailLines(entry, textW);
        detailScroll = Math.clamp(detailScroll, 0, Math.max(0, lines.size() - rowsFit));
        List<String> editable = canEdit(entry) ? PacketEdit.editable(currentPacket(entry)) : List.of();
        for (int i = 0; i < rowsFit && detailScroll + i < lines.size(); i++) {
            DetailLine line = lines.get(detailScroll + i);
            int y = bodyTop + i * 10;
            int x = x0 + 4 + line.depth() * 8;
            boolean canPick = line.depth() == 0 && editable.contains(line.name());
            if (canPick && line.name().equals(selectedField)) {
                context.fill(x0 + 2, y - 1, x1 - 2, y + 9, 0xFF2F5C8E);
            }
            if (line.name().isEmpty()) {
                context.text(this.font, line.value(), x, y, 0xFFE0E0E0, false);
                continue;
            }
            String name = line.name() + ": ";
            context.text(this.font, name, x, y, canPick ? 0xFF9FD0FF : 0xFF9AA4B2, false);
            context.text(this.font, this.font.plainSubstrByWidth(line.value(), Math.max(20, x1 - 4 - x - this.font.width(name))),
                    x + this.font.width(name), y, 0xFFE0E0E0, false);
        }
        if (lines.size() > rowsFit) {
            context.text(this.font, (detailScroll + 1) + "-" + Math.min(lines.size(), detailScroll + rowsFit) + "/" + lines.size(),
                    x1 - 6 - this.font.width("000-000/000"), top + 4, 0xFF6F7886, false);
        }
        if (editing) {
            context.text(this.font, selectedField, x0 + 4, y1 - 32, 0xFF9FD0FF, false);
        } else if (!editable.isEmpty()) {
            context.text(this.font, "Click a blue field to edit it", x1 - 6 - this.font.width("Click a blue field to edit it"),
                    y1 - 12, 0xFF6F7886, false);
        }
    }

    private void renderPanel(GuiGraphicsExtractor context, int bottom) {
        switch (panel) {
            case STATS -> renderStats(context, bottom);
            case RULES -> renderRules(context, bottom);
            case FILES -> renderFiles(context, bottom);
        }
    }

    private int panelLeft() {
        return x1 - STATS_W;
    }

    private void renderRules(GuiGraphicsExtractor context, int bottom) {
        int left = panelLeft();
        context.fill(left, listTop - 2, x1, bottom, 0xAA151515);
        int x = left + 5;
        int y = listTop + 2;
        context.text(this.font, "Rules", x, y, 0xFFCCCCCC, false);
        y += 12;
        List<PacketRules.Rule> rules = PacketInspectorModule.RULES.all();
        if (rules.isEmpty()) {
            for (String line : wrap("Select a packet, then Drop type or Break on type. Break stops recording at the packet.", STATS_W - 10)) {
                context.text(this.font, line, x, y, 0xFF777777, false);
                y += 10;
            }
            return;
        }
        for (PacketRules.Rule rule : rules) {
            if (y > bottom - 12) {
                break;
            }
            int color = !rule.enabled ? 0xFF666666 : rule.action == PacketRules.Action.DROP ? 0xFFFF8A80 : 0xFFFFD66B;
            context.text(this.font, this.font.plainSubstrByWidth(rule.describe() + " · " + rule.hits, STATS_W - 24), x, y, color, false);
            context.text(this.font, "x", x1 - 5 - this.font.width("x"), y, 0xFFAAAAAA, false);
            y += 11;
        }
        context.text(this.font, "Click a rule to turn it off or on, x removes it", x, bottom - 10, 0xFF6F7886, false);
    }

    private void renderFiles(GuiGraphicsExtractor context, int bottom) {
        int left = panelLeft();
        context.fill(left, listTop - 2, x1, bottom, 0xAA151515);
        int x = left + 5;
        int y = listTop + 2;
        context.text(this.font, "Saved captures", x, y, 0xFFCCCCCC, false);
        y += 12;
        if (captureFiles.isEmpty()) {
            context.text(this.font, "None yet. Press Save.", x, y, 0xFF777777, false);
        }
        for (String name : captureFiles) {
            if (y > bottom - 12) {
                break;
            }
            context.text(this.font, this.font.plainSubstrByWidth(name.replace(PacketCapture.EXTENSION, ""), STATS_W - 10), x, y, 0xFF9FD0FF, false);
            y += 11;
        }
    }

    /** Right panel: bandwidth graphs, the pinned packet's rate, most frequent and biggest packet types. */
    private void renderStats(GuiGraphicsExtractor context, int bottom) {
        long now = System.currentTimeMillis();
        int left = panelLeft();
        int right = x1;
        context.fill(left, listTop - 2, right, bottom, 0xAA151515);
        int x = left + 5;
        int y = listTop + 2;
        int w = STATS_W - 10;

        long[] in = log.bytesIn().history(now);
        long[] out = log.bytesOut().history(now);
        context.text(this.font, "▼ " + PacketTraffic.bytes(log.bytesIn().average(now, 5)) + "/s", x, y, 0xFF8FD3FF, false);
        String outText = "▲ " + PacketTraffic.bytes(log.bytesOut().average(now, 5)) + "/s";
        context.text(this.font, outText, right - 5 - this.font.width(outText), y, 0xFFFFC27A, false);
        y += 11;
        y = graph(context, x, y, w, 34, in, out, 0xFF8FD3FF, 0xFFFFC27A) + 3;
        String packets = String.format(java.util.Locale.ROOT, "%.0f in/s · %.0f out/s", log.packetsIn().average(now, 5), log.packetsOut().average(now, 5));
        context.text(this.font, packets, x, y, 0xFF9AA4B2, false);
        y += 10;
        if (log.bytesIn().total() == 0 && log.size() > 0) {
            context.text(this.font, "Sizes are known on servers only", x, y, 0xFF777777, false);
            y += 10;
        }

        String pinned = log.pinned();
        if (pinned != null) {
            y += 4;
            long[] rate = log.pinnedRate().history(now);
            long max = 1;
            for (long value : rate) {
                max = Math.max(max, value);
            }
            context.text(this.font, this.font.plainSubstrByWidth(pinned, w), x, y, 0xFFC6A0FF, false);
            y += 10;
            context.text(this.font, "now " + rate[rate.length - 1] + "/s · max " + max + "/s", x, y, 0xFF9AA4B2, false);
            y += 11;
            y = graph(context, x, y, w, 26, rate, null, 0xFFC6A0FF, 0) + 3;
        }

        y += 4;
        context.text(this.font, "Most frequent", x, y, 0xFFCCCCCC, false);
        y += 10;
        for (Map.Entry<String, Long> entry : log.topCounts(5)) {
            if (y > bottom - 20) {
                break;
            }
            context.text(this.font, this.font.plainSubstrByWidth(entry.getValue() + "× " + shortName(entry.getKey()), w), x, y, 0xFF888888, false);
            y += 9;
        }
        List<Map.Entry<String, Long>> biggest = log.topBytes(5);
        if (!biggest.isEmpty() && y < bottom - 30) {
            y += 4;
            context.text(this.font, "Most bytes", x, y, 0xFFCCCCCC, false);
            y += 10;
            for (Map.Entry<String, Long> entry : biggest) {
                if (y > bottom - 10) {
                    break;
                }
                context.text(this.font, this.font.plainSubstrByWidth(PacketTraffic.bytes(entry.getValue()) + "  " + shortName(entry.getKey()), w), x, y, 0xFF888888, false);
                y += 9;
            }
        }
    }

    private static String shortName(String key) {
        return key.replace("Clientbound", "").replace("Serverbound", "").replace("Packet", "");
    }

    /** Bar graph of one or two series (second drawn on top, half width) scaled to their common maximum. */
    private int graph(GuiGraphicsExtractor context, int x, int y, int w, int h, long[] a, long[] b, int colorA, int colorB) {
        context.fill(x, y, x + w, y + h, 0xFF0C0C0C);
        long max = 1;
        for (int i = 0; i < a.length; i++) {
            max = Math.max(max, a[i]);
            if (b != null) {
                max = Math.max(max, b[i]);
            }
        }
        double barW = w / (double) a.length;
        for (int i = 0; i < a.length; i++) {
            int bx1 = x + (int) Math.round(i * barW);
            int bx2 = Math.max(bx1 + 1, x + (int) Math.round((i + 1) * barW) - 1);
            int ha = (int) Math.round(a[i] * (double) h / max);
            if (ha > 0) {
                context.fill(bx1, y + h - ha, bx2, y + h, colorA);
            }
            if (b != null) {
                int hb = (int) Math.round(b[i] * (double) h / max);
                if (hb > 0) {
                    context.fill(bx1, y + h - hb, bx1 + Math.max(1, (bx2 - bx1) / 2), y + h, colorB);
                }
            }
        }
        return y + h;
    }

    private List<String> wrap(String text, int maxWidth) {
        List<String> lines = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (char c : text.toCharArray()) {
            current.append(c);
            if (this.font.width(current.toString()) > maxWidth) {
                current.setLength(current.length() - 1);
                lines.add(current.toString());
                current.setLength(0);
                current.append(c);
            }
        }
        if (!current.isEmpty()) {
            lines.add(current.toString());
        }
        return lines;
    }

    private PacketLog.Entry selected() {
        for (PacketLog.Entry entry : rows == null ? List.<PacketLog.Entry>of() : rows) {
            if (entry.id() == selectedId) {
                return entry;
            }
        }
        return null;
    }

    private void copySelected() {
        PacketLog.Entry entry = selected();
        if (entry != null) {
            StringBuilder text = new StringBuilder(entry.direction().name() + " " + entry.name() + " (" + entry.phase() + ")");
            List<PacketLog.Field> fields = fieldsOf(entry);
            if (fields.isEmpty()) {
                text.append(": ").append(entry.details());
            }
            for (PacketLog.Field field : fields) {
                text.append('\n').append("  ".repeat(field.depth() + 1)).append(field.name()).append(": ").append(field.value());
            }
            Notices.copy(text.toString());
            status = "Copied.";
        }
    }

    /** Handles a click that no widget took; true when it did something. */
    public boolean mouseClicked(double mouseX, double mouseY) {
        if (mouseX < x0 || mouseX >= x1) {
            return false;
        }
        int listBottom = listBottom();
        if (mouseY >= listTop && mouseY < listBottom && mouseX < listRight()) {
            int index = scroll + (int) ((mouseY - listTop) / ROW_H);
            if (index >= 0 && index < rows.size()) {
                selectedId = rows.get(index).id();
                selectedField = null;
                detailScroll = 0;
                paused = !offline();
                updateLabels();
                return true;
            }
        }
        if (panelOpen() && mouseX >= panelLeft() && mouseY >= listTop && mouseY < listBottom) {
            return clickPanel(mouseX, mouseY);
        }
        if (mouseY >= detailTop() && mouseY < y1 && selected() != null) {
            return clickDetail(mouseY);
        }
        return false;
    }

    private boolean clickPanel(double x, double y) {
        int row = (int) ((y - (listTop + 14)) / 11);
        if (row < 0) {
            return false;
        }
        if (panel == Panel.RULES) {
            List<PacketRules.Rule> rules = PacketInspectorModule.RULES.all();
            if (row < rules.size()) {
                if (x > x1 - 16) {
                    PacketInspectorModule.RULES.remove(row);
                } else {
                    rules.get(row).enabled = !rules.get(row).enabled;
                }
                PacketInspectorModule.saveRules();
                return true;
            }
        } else if (panel == Panel.FILES && row < captureFiles.size()) {
            PacketInspectorModule.openCapture(Minecraft.getInstance(), captureFiles.get(row));
            return true;
        }
        return false;
    }

    /** Clicking a blue field in the detail pane picks it for editing. */
    private boolean clickDetail(double y) {
        PacketLog.Entry entry = selected();
        if (!canEdit(entry)) {
            return false;
        }
        boolean edited = DRAFTS.containsKey(entry.id());
        int bodyTop = detailTop() + (edited ? 26 : 16);
        int index = detailScroll + (int) ((y - bodyTop) / 10);
        List<DetailLine> lines = detailLines(entry, x1 - x0 - 8);
        if (y < bodyTop || index < 0 || index >= lines.size()) {
            return false;
        }
        DetailLine line = lines.get(index);
        if (line.depth() == 0 && PacketEdit.editable(currentPacket(entry)).contains(line.name())) {
            selectedField = line.name();
            editBox.setValue(line.value());
            focus.accept(editBox);
            updateLabels();
            return true;
        }
        return false;
    }

    public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount) {
        if (mouseX < x0 || mouseX >= x1 || mouseY < y0 || mouseY >= y1) {
            return false;
        }
        int step = (int) Math.signum(verticalAmount);
        if (mouseY >= detailTop()) {
            detailScroll = Math.max(0, detailScroll - step * 3);
            return true;
        }
        scroll = Math.clamp(scroll - step * 3, 0, Math.max(0, rows.size() - visibleRows()));
        return true;
    }
}
