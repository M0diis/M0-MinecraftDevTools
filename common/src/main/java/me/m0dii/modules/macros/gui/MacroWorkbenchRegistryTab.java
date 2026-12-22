package me.m0dii.modules.macros.gui;

import me.m0dii.gui.theme.Notices;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedWidgets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Workbench "Registries" tab: every registry the client knows, its entries and the tags they belong to. Reads the
 * connected world's registries, so datapack and mod entries show up; without a world only the built-in ones do.
 */
final class MacroWorkbenchRegistryTab {
    private static final int GAP = Theme.GAP_S;
    private static final int LINE_H = 10;
    private static final int TAG_COLOR = 0xFF8FD3FF;

    private static String selectedRegistry = "minecraft:block";
    private static boolean tagsMode;
    private static boolean untaggedOnly;
    private static String search = "";
    private static String selectedEntry;
    private static String selectedTag;

    private final MacroWorkbenchScreen owner;
    private final List<AbstractWidget> widgets;
    private final UiSelectionList list = new UiSelectionList(0, 0, 1, 1);

    /** Every registry by id, from the world when there is one. */
    private final Map<String, Registry<?>> registries = new TreeMap<>();
    private boolean fromWorld;
    private boolean picking;
    private List<String> rows = new ArrayList<>();
    /** Entry id to the tags it is in, and tag id to its members, for the selected registry. */
    private final Map<String, List<String>> tagsOfEntry = new HashMap<>();
    private final Map<String, List<String>> membersOfTag = new TreeMap<>();
    private List<String> entryIds = List.of();
    private String loadedRegistry;

    private Button registryButton;
    private Button entriesButton;
    private Button tagsButton;
    private Button untaggedButton;
    private Button copyIdButton;
    private Button copyCommandButton;
    private EditBox searchField;
    private int paneX;
    private int paneY;
    private int paneW;
    private int paneH;
    private int detailScroll;
    private String status = "";
    private List<Line> detail = List.of();

    /** A line in the detail pane; lines with an action jump somewhere when clicked. */
    private record Line(String text, int color, Runnable action) {
    }

    MacroWorkbenchRegistryTab(MacroWorkbenchScreen owner, List<AbstractWidget> widgets) {
        this.owner = owner;
        this.widgets = widgets;
        this.list.setRowHeight(18);
        this.list.setAllowNoSelection(true);
        this.list.setRowPainter(this::paintRow);
    }

    private <T extends AbstractWidget> T register(T widget) {
        this.widgets.add(widget);
        this.owner.addRenderableWidget(widget);
        return widget;
    }

    private Button button(String label, Runnable action, int width) {
        return register(Button.builder(Component.literal(label), b -> {
            action.run();
            rebuild();
        }).bounds(0, 0, width, Theme.CONTROL_H).build());
    }

    void initWidgets() {
        Font font = this.owner.workbenchTextRenderer();
        int left = this.owner.contentLeft();
        int right = this.owner.contentRight();
        int top = this.owner.contentTop();

        ToolbarFlow flow = new ToolbarFlow(left, right, top, Theme.CONTROL_H, GAP);
        this.registryButton = flow.place(button("Registry", () -> this.picking = !this.picking, 190), 190);
        this.entriesButton = flow.place(button("Entries", () -> {
            tagsMode = false;
            this.picking = false;
        }, font.width("Entries") + 16), font.width("Entries") + 16);
        this.tagsButton = flow.place(button("Tags", () -> {
            tagsMode = true;
            this.picking = false;
        }, font.width("Tags") + 16), font.width("Tags") + 16);
        this.untaggedButton = flow.place(button("Untagged", () -> untaggedOnly = !untaggedOnly,
                font.width("Untagged") + 16), font.width("Untagged") + 16);
        this.untaggedButton.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                "Only entries that are in no tag")));
        ToolbarFlow second = new ToolbarFlow(left, right, flow.bottom() + GAP, Theme.CONTROL_H, GAP);
        int searchW = Math.max(120, right - left);
        this.searchField = second.place(register(new EditBox(font, 0, 0, searchW, Theme.CONTROL_H, Component.literal("Search"))), searchW);
        this.searchField.setMaxLength(80);
        this.searchField.setHint(Component.literal("Search: words, #tag to filter by tag, @namespace"));
        this.searchField.setValue(search);
        this.searchField.setResponder(value -> {
            search = value;
            rebuild();
        });
        int listTop = second.bottom() + Theme.GAP_M;

        int bottom = this.owner.contentBottom();
        int total = right - left;
        int listW = Math.clamp(Math.round(total * 0.5f), 150, Math.max(150, total - 200));
        this.list.setBounds(left, listTop, listW, Math.max(40, bottom - listTop));
        this.paneX = left + listW + Theme.GAP_L;
        this.paneW = right - this.paneX;
        this.paneY = listTop;
        this.paneH = bottom - listTop;

        int inner = this.paneW - Theme.GAP_M * 2;
        int buttonY = this.paneY + this.paneH - Theme.CONTROL_H - Theme.GAP_M;
        int half = Math.max(40, (inner - GAP) / 2);
        this.copyIdButton = button("Copy id", this::copyId, half);
        this.copyIdButton.setPosition(this.paneX + Theme.GAP_M, buttonY);
        this.copyCommandButton = button(half < this.owner.workbenchTextRenderer().width("Copy command") + 8 ? "Cmd" : "Copy command",
                this::copyCommand, half);
        this.copyCommandButton.setPosition(this.paneX + Theme.GAP_M + half + GAP, buttonY);
        refresh();
    }

    // ---- data ---------------------------------------------------------------------------------------------------

    /** Re-reads the registries; the world may have changed since the tab was last open. */
    void refresh() {
        this.registries.clear();
        for (Registry<?> registry : BuiltInRegistries.REGISTRY) {
            this.registries.put(registry.key().identifier().toString(), registry);
        }
        var level = Minecraft.getInstance().level;
        this.fromWorld = level != null;
        if (level != null) {
            level.registryAccess().registries().forEach(entry ->
                    this.registries.put(entry.key().identifier().toString(), entry.value()));
        }
        if (!this.registries.containsKey(selectedRegistry)) {
            selectedRegistry = "minecraft:block";
        }
        this.loadedRegistry = null;
        this.detailScroll = 0;
        rebuild();
    }

    @SuppressWarnings("unchecked")
    private Registry<Object> current() {
        return (Registry<Object>) this.registries.get(selectedRegistry);
    }

    /** Reads entries and tags of the selected registry once, then filters them for the list. */
    private void rebuild() {
        Registry<Object> registry = current();
        if (registry == null) {
            return;
        }
        if (!selectedRegistry.equals(this.loadedRegistry)) {
            this.loadedRegistry = selectedRegistry;
            this.tagsOfEntry.clear();
            this.membersOfTag.clear();
            List<String> ids = new ArrayList<>();
            for (Identifier id : registry.keySet()) {
                ids.add(id.toString());
            }
            ids.sort(String::compareTo);
            this.entryIds = ids;
            registry.getTags().forEach(named -> {
                String tag = named.key().location().toString();
                List<String> members = new ArrayList<>();
                named.stream().forEach(holder -> holder.unwrapKey().ifPresent(key -> {
                    String id = key.identifier().toString();
                    members.add(id);
                    this.tagsOfEntry.computeIfAbsent(id, k -> new ArrayList<>()).add(tag);
                }));
                members.sort(String::compareTo);
                this.membersOfTag.put(tag, members);
            });
            this.tagsOfEntry.values().forEach(tags -> tags.sort(String::compareTo));
        }
        String[] words = search.isBlank() ? new String[0] : search.trim().toLowerCase(Locale.ROOT).split("\\s+");
        List<String> source;
        if (this.picking) {
            source = new ArrayList<>(this.registries.keySet());
        } else if (tagsMode) {
            source = new ArrayList<>(this.membersOfTag.keySet());
        } else {
            source = this.entryIds;
        }
        List<String> result = new ArrayList<>();
        for (String id : source) {
            if (matches(id, words)) {
                result.add(id);
            }
        }
        this.rows = result;
        this.list.setRows(result);
        String current = this.picking ? selectedRegistry : tagsMode ? selectedTag : selectedEntry;
        this.list.setSelectedIndex(current == null ? -1 : result.indexOf(current));
        this.detail = buildDetail();
        this.detailScroll = Math.min(this.detailScroll, Math.max(0, this.detail.size()));
    }

    private boolean matches(String id, String[] words) {
        for (String word : words) {
            if (word.startsWith("#") && word.length() > 1 && !tagsMode && !this.picking) {
                boolean inTag = false;
                for (String tag : this.tagsOfEntry.getOrDefault(id, List.of())) {
                    inTag |= tag.contains(word.substring(1));
                }
                if (!inTag) {
                    return false;
                }
            } else if (word.startsWith("@") && word.length() > 1) {
                if (!id.startsWith(word.substring(1) + ":")) {
                    return false;
                }
            } else if (!id.contains(word)) {
                return false;
            }
        }
        return !(untaggedOnly && !tagsMode && !this.picking && this.tagsOfEntry.containsKey(id));
    }

    private List<Line> buildDetail() {
        List<Line> lines = new ArrayList<>();
        Registry<Object> registry = current();
        if (registry == null) {
            return lines;
        }
        if (this.picking) {
            lines.add(new Line("Pick a registry from the list.", Theme.TEXT_MUTED, null));
            lines.add(new Line(this.registries.size() + " registries, "
                    + (this.fromWorld ? "including datapack ones from this world." : "built-in only. Join a world to see datapack ones."),
                    Theme.TEXT_DIM, null));
            return lines;
        }
        if (tagsMode) {
            List<String> members = selectedTag == null ? null : this.membersOfTag.get(selectedTag);
            if (members == null) {
                lines.add(new Line("Select a tag on the left.", Theme.TEXT_MUTED, null));
                return lines;
            }
            lines.add(new Line(members.size() + " entries. Click one to open it.", Theme.TEXT_MUTED, null));
            for (String member : members) {
                lines.add(new Line(member, Theme.TEXT, () -> openEntry(member)));
            }
            return lines;
        }
        if (selectedEntry == null || !this.entryIds.contains(selectedEntry)) {
            lines.add(new Line("Select an entry on the left.", Theme.TEXT_MUTED, null));
            return lines;
        }
        String namespace = selectedEntry.substring(0, selectedEntry.indexOf(':'));
        lines.add(new Line(namespace.equals("minecraft") ? "Vanilla entry"
                : "Added by \"" + namespace + "\" (a mod or datapack)", Theme.TEXT_MUTED, null));
        Identifier id = Identifier.tryParse(selectedEntry);
        Object value = id == null ? null : registry.getOptional(id).orElse(null);
        if (value instanceof Block block) {
            lines.add(new Line("Block properties", Theme.TEXT_MUTED, null));
            Property<?>[] properties = block.getStateDefinition().getProperties().toArray(new Property<?>[0]);
            if (properties.length == 0) {
                lines.add(new Line("  none", Theme.TEXT_DIM, null));
            }
            for (Property<?> property : properties) {
                lines.add(new Line("  " + property.getName() + ": " + describeValues(property), Theme.TEXT, null));
            }
        } else if (value instanceof Item item) {
            lines.add(new Line("Max stack size: " + new ItemStack(item).getMaxStackSize(), Theme.TEXT, null));
        } else if (value != null) {
            lines.add(new Line("Type: " + value.getClass().getSimpleName(), Theme.TEXT_DIM, null));
        }
        List<String> tags = this.tagsOfEntry.getOrDefault(selectedEntry, List.of());
        lines.add(new Line(tags.isEmpty() ? "In no tag" : "In " + tags.size() + " tags. Click one to see its members.",
                Theme.TEXT_MUTED, null));
        for (String tag : tags) {
            lines.add(new Line("  #" + tag, TAG_COLOR, () -> openTag(tag)));
        }
        return lines;
    }

    private static <T extends Comparable<T>> String describeValues(Property<T> property) {
        List<String> names = new ArrayList<>();
        for (T possible : property.getPossibleValues()) {
            names.add(property.getName(possible));
        }
        String joined = String.join(", ", names);
        return joined.length() > 60 ? names.size() + " values" : joined;
    }

    private void openEntry(String id) {
        tagsMode = false;
        selectedEntry = id;
        search = "";
        this.searchField.setValue("");
        this.detailScroll = 0;
        rebuild();
        scrollListTo(id);
    }

    private void openTag(String tag) {
        tagsMode = true;
        selectedTag = tag;
        search = "";
        this.searchField.setValue("");
        this.detailScroll = 0;
        rebuild();
        scrollListTo(tag);
    }

    private void scrollListTo(String id) {
        this.list.setSelectedIndex(this.rows.indexOf(id));
    }

    // ---- actions ------------------------------------------------------------------------------------------------

    private String selectedId() {
        return this.picking ? null : tagsMode ? selectedTag : selectedEntry;
    }

    private void copyId() {
        String id = selectedId();
        if (id != null) {
            Notices.copy(tagsMode ? "#" + id : id);
            this.status = "Copied " + (tagsMode ? "#" + id : id) + ".";
        }
    }

    /** A command that uses the selected entry, for the registries where one makes sense. */
    private String commandFor(String id) {
        if (id == null || tagsMode) {
            return null;
        }
        return switch (selectedRegistry) {
            case "minecraft:item" -> "/give @s " + id;
            case "minecraft:block" -> "/setblock ~ ~ ~ " + id;
            case "minecraft:entity_type" -> "/summon " + id + " ~ ~ ~";
            case "minecraft:enchantment" -> "/enchant @s " + id;
            case "minecraft:mob_effect" -> "/effect give @s " + id;
            case "minecraft:sound_event" -> "/playsound " + id + " master @s";
            default -> null;
        };
    }

    private void copyCommand() {
        String command = commandFor(selectedId());
        if (command != null) {
            Notices.copy(command);
            this.status = "Copied " + command;
        }
    }

    // ---- rendering and input ------------------------------------------------------------------------------------

    private static ItemStack iconOf(String registryId, String id) {
        if (!registryId.equals("minecraft:item") && !registryId.equals("minecraft:block")) {
            return ItemStack.EMPTY;
        }
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null) {
            return ItemStack.EMPTY;
        }
        return BuiltInRegistries.ITEM.getOptional(identifier).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private void paintRow(GuiGraphicsExtractor context, Font font, int row, int x, int y, int width, int height,
                          boolean selected, boolean hovered) {
        if (row >= this.rows.size()) {
            return;
        }
        String id = this.rows.get(row);
        int textX = x + 4;
        String suffix = "";
        if (this.picking) {
            Registry<?> registry = this.registries.get(id);
            suffix = registry == null ? "" : Integer.toString(registry.size());
        } else if (tagsMode) {
            suffix = Integer.toString(this.membersOfTag.getOrDefault(id, List.of()).size());
        } else {
            ItemStack icon = iconOf(selectedRegistry, id);
            if (!icon.isEmpty()) {
                context.item(icon, x + 2, y + Math.max(0, (height - 16) / 2));
                textX = x + 22;
            }
        }
        int suffixW = suffix.isEmpty() ? 0 : font.width(suffix) + 6;
        boolean vanilla = id.startsWith("minecraft:");
        String name = vanilla ? id.substring(10) : id;
        context.text(font, ThemeDraw.fit(font, name, width - (textX - x) - suffixW - 2), textX, y + (height - 8) / 2,
                vanilla ? Theme.TEXT : 0xFFFFD66B, false);
        if (!suffix.isEmpty()) {
            context.text(font, suffix, x + width - font.width(suffix) - 4, y + (height - 8) / 2, Theme.TEXT_DIM, false);
        }
    }

    void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        Font font = this.owner.workbenchTextRenderer();
        this.list.extractRenderState(context, font, mouseX, mouseY);

        String registryName = selectedRegistry.startsWith("minecraft:") ? selectedRegistry.substring(10) : selectedRegistry;
        this.registryButton.setMessage(Component.literal(ThemeDraw.fit(font, "Registry: " + registryName + (this.picking ? " ▴" : " ▾"),
                this.registryButton.getWidth() - 12)));
        ThemedWidgets.selected(this.registryButton, this.picking);
        ThemedWidgets.selected(this.entriesButton, !tagsMode);
        ThemedWidgets.selected(this.tagsButton, tagsMode);
        ThemedWidgets.selected(this.untaggedButton, untaggedOnly);
        this.untaggedButton.active = !tagsMode && !this.picking;

        ThemeDraw.card(context, this.paneX, this.paneY, this.paneW, this.paneH);
        int tx = this.paneX + Theme.GAP_M;
        int inner = this.paneW - Theme.GAP_M * 2;
        String id = selectedId();
        String command = commandFor(id);
        this.copyIdButton.active = id != null;
        this.copyCommandButton.active = command != null;
        this.copyCommandButton.setTooltip(command == null ? null
                : net.minecraft.client.gui.components.Tooltip.create(Component.literal(command)));

        int y = this.paneY + Theme.GAP_M;
        if (id != null) {
            ItemStack icon = tagsMode ? ItemStack.EMPTY : iconOf(selectedRegistry, id);
            int titleX = tx;
            if (!icon.isEmpty()) {
                context.item(icon, tx, y - 4);
                titleX += 22;
            }
            context.text(font, ThemeDraw.fit(font, (tagsMode ? "#" : "") + id, inner - (titleX - tx)), titleX, y + 1, Theme.TEXT, false);
        } else {
            context.text(font, this.picking ? "Registries" : tagsMode ? "Tags" : "Entries", tx, y + 1, Theme.TEXT, false);
        }
        y += 18;

        int bodyBottom = this.paneY + this.paneH - Theme.CONTROL_H - Theme.GAP_M * 2 - 12;
        int rowsFit = Math.max(1, (bodyBottom - y) / LINE_H);
        this.detailScroll = Math.clamp(this.detailScroll, 0, Math.max(0, this.detail.size() - rowsFit));
        for (int i = 0; i < rowsFit && this.detailScroll + i < this.detail.size(); i++) {
            Line line = this.detail.get(this.detailScroll + i);
            int ly = y + i * LINE_H;
            boolean hover = line.action() != null && mouseX >= tx && mouseX < tx + inner && mouseY >= ly && mouseY < ly + LINE_H;
            context.text(font, ThemeDraw.fit(font, line.text(), inner), tx, ly, hover ? 0xFFFFFFFF : line.color(), false);
        }
        if (this.detail.size() > rowsFit) {
            String position = (this.detailScroll + 1) + "-" + Math.min(this.detail.size(), this.detailScroll + rowsFit)
                    + "/" + this.detail.size();
            context.text(font, position, this.paneX + this.paneW - Theme.GAP_M - font.width(position), this.paneY + Theme.GAP_M + 1,
                    Theme.TEXT_DIM, false);
        }
        String footer = this.status.isEmpty()
                ? (this.fromWorld ? "Client view: tags as the server synced them" : "Built-in registries only. Join a world for the rest.")
                : this.status;
        context.text(font, ThemeDraw.fit(font, footer, inner), tx, this.paneY + this.paneH - Theme.CONTROL_H - Theme.GAP_M * 2 - 8,
                this.status.isEmpty() ? Theme.TEXT_DIM : Theme.TEXT_MUTED, false);
    }

    boolean handleMouseClick(double mouseX, double mouseY, int button) {
        if (button != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        if (this.list.handleMouseClick(mouseX, mouseY)) {
            if (this.list.lastClickWasScrollbar()) {
                return true;
            }
            int index = this.list.selectedIndex();
            if (index >= 0 && index < this.rows.size()) {
                String id = this.rows.get(index);
                this.status = "";
                this.detailScroll = 0;
                if (this.picking) {
                    selectedRegistry = id;
                    this.picking = false;
                    selectedEntry = null;
                    selectedTag = null;
                    search = "";
                    this.searchField.setValue("");
                } else if (tagsMode) {
                    selectedTag = id;
                } else {
                    selectedEntry = id;
                }
                rebuild();
            }
            return true;
        }
        int tx = this.paneX + Theme.GAP_M;
        int top = this.paneY + Theme.GAP_M + 18;
        if (mouseX >= tx && mouseX < this.paneX + this.paneW && mouseY >= top) {
            int index = this.detailScroll + (int) ((mouseY - top) / LINE_H);
            if (index >= 0 && index < this.detail.size() && this.detail.get(index).action() != null) {
                this.detail.get(index).action().run();
                return true;
            }
        }
        return false;
    }

    boolean handleMouseScroll(double mouseX, double mouseY, double verticalAmount) {
        if (mouseX >= this.paneX && mouseX < this.paneX + this.paneW && mouseY >= this.paneY && mouseY < this.paneY + this.paneH) {
            this.detailScroll = Math.max(0, this.detailScroll - (int) Math.signum(verticalAmount) * 3);
            return true;
        }
        return this.list.handleMouseScroll(mouseX, mouseY, verticalAmount);
    }
}
