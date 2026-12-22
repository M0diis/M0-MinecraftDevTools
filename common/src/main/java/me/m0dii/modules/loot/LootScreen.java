package me.m0dii.modules.loot;

import me.m0dii.gui.theme.Notices;
import me.m0dii.gui.local.StatTable;
import me.m0dii.gui.local.ToolbarFlow;
import me.m0dii.gui.local.UiSelectionList;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * Shows the loot table of whatever you looked at: every pool and entry with its chance, and what comes out of the
 * real table when it is rolled many times, next to what its structure predicts.
 */
public final class LootScreen extends Screen implements ThemedScreen {
    private static final int PAD = 8;

    private static boolean showSimulation = true;

    private final @Nullable Screen parent;
    private final UiSelectionList list = new UiSelectionList(0, 0, 1, 1);
    private final StatTable table = new StatTable("Per roll", "Chance", "Least/most", "Expected");
    /** The simulation is a table with icons; the structure and the not-rolled-yet messages are plain rows. */
    private boolean tableMode;
    private String summary = "";
    private LootModule.@Nullable View shown;
    private Button rollsButton;
    private Button killedButton;
    private Button heldButton;
    private Button viewButton;
    private String status = "";
    private int listTop;

    public LootScreen(@Nullable Screen parent) {
        super(Component.literal("Loot viewer"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        LootModule module = LootModule.INSTANCE;
        ToolbarFlow flow = new ToolbarFlow(PAD, this.width - PAD, 22, 18, 4);
        this.addRenderableWidget(flow.place(Button.builder(Component.literal("Look at crosshair"), b -> {
            status = module.lookAt(this.minecraft);
            // The crosshair is under the screen, so a look has to happen with the screen out of the way.
        }).bounds(0, 0, 10, 18).build(), 100));
        viewButton = this.addRenderableWidget(flow.place(Button.builder(Component.literal(""), b -> {
            showSimulation = !showSimulation;
            shown = null;
            updateLabels();
        }).bounds(0, 0, 10, 18).build(), 110));
        rollsButton = this.addRenderableWidget(flow.place(Button.builder(Component.literal(""), b -> {
            module.cycleRolls();
            updateLabels();
        }).bounds(0, 0, 10, 18).build(), 80));
        killedButton = this.addRenderableWidget(flow.place(Button.builder(Component.literal(""), b -> {
            module.setKilledByPlayer(!module.killedByPlayer());
            updateLabels();
        }).bounds(0, 0, 10, 18).build(), 118));
        heldButton = this.addRenderableWidget(flow.place(Button.builder(Component.literal(""), b -> {
            module.setUseHeldItem(!module.useHeldItem());
            updateLabels();
        }).bounds(0, 0, 10, 18).build(), 104));
        this.addRenderableWidget(flow.place(Button.builder(Component.literal("Roll"), b -> status = module.again())
                .bounds(0, 0, 10, 18).build(), 40));
        this.addRenderableWidget(flow.place(Button.builder(Component.literal("Copy"), b -> copy())
                .bounds(0, 0, 10, 18).build(), 44));
        this.addRenderableWidget(flow.place(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(0, 0, 10, 18).build(), 44));
        listTop = flow.bottom() + 38;
        shown = null;
        updateLabels();
    }

    private void updateLabels() {
        LootModule module = LootModule.INSTANCE;
        viewButton.setMessage(Component.literal(showSimulation ? "Showing: rolls" : "Showing: structure"));
        rollsButton.setMessage(Component.literal("Rolls: " + module.rolls()));
        killedButton.setMessage(Component.literal(module.killedByPlayer() ? "Killed by player" : "Not killed by player"));
        heldButton.setMessage(Component.literal(module.useHeldItem() ? "Held item: used" : "Held item: ignored"));
    }

    private void copy() {
        LootModule.View view = LootModule.INSTANCE.view();
        if (view == null) {
            status = "Nothing to copy yet.";
            return;
        }
        LootPayloads.ReplyPayload reply = view.reply();
        Notices.copy(LootFormat.report(reply.kind() + " " + reply.tableId(),
                view.table(), view.expected(), reply.stats(), reply.rolls(), reply.emptyRolls()));
        status = "Copied the report.";
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    private void refresh(LootModule.View view) {
        shown = view;
        LootPayloads.ReplyPayload reply = view.reply();
        List<String> rows = showSimulation
                ? LootFormat.simulation(reply.stats(), reply.rolls(), reply.emptyRolls(), expected(view))
                : LootFormat.structure(view.table());
        this.tableMode = showSimulation && reply.rolls() > 0 && !reply.stats().isEmpty();
        if (this.tableMode) {
            this.summary = String.format(java.util.Locale.ROOT, "%d rolls, %d gave nothing (%.1f%%)", reply.rolls(),
                    reply.emptyRolls(), 100.0 * reply.emptyRolls() / reply.rolls());
            this.table.setRows(simulationRows(reply, expected(view)));
        } else {
            this.summary = "";
            list.setRows(rows);
        }
    }

    private static List<StatTable.Row> simulationRows(LootPayloads.ReplyPayload reply, Map<String, Double> expected) {
        List<StatTable.Row> out = new java.util.ArrayList<>();
        for (LootPayloads.StatLine line : reply.stats()) {
            String name = LootAnalysis.shorten(line.item());
            double chance = 100.0 * line.rollsWith() / reply.rolls();
            Double predicted = expected.get(name);
            Identifier id = Identifier.tryParse(line.item());
            Item item = id == null ? Items.BARRIER : BuiltInRegistries.ITEM.getValue(id);
            out.add(new StatTable.Row(new ItemStack(item == null ? Items.BARRIER : item), name, new String[]{
                    LootFormat.decimal((double) line.total() / reply.rolls()),
                    String.format(java.util.Locale.ROOT, "%.1f%%", chance),
                    line.minPerRoll() + "-" + line.maxPerRoll(),
                    predicted == null ? "-" : LootFormat.decimal(predicted)}, new int[]{
                    Theme.TEXT, chance >= 50 ? 0xFF3FB950 : chance >= 10 ? 0xFFE3B341 : Theme.TEXT_MUTED,
                    Theme.TEXT_DIM, Theme.TEXT_DIM}));
        }
        return out;
    }

    private static Map<String, Double> expected(LootModule.View view) {
        return view.expected().perRoll();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        // Background and widgets first (the background blurs, which may happen once per frame); text goes on top.
        super.extractRenderState(context, mouseX, mouseY, delta);
        LootModule.View view = LootModule.INSTANCE.view();
        if (view != shown && view != null) {
            refresh(view);
        }
        context.text(this.font, "Loot viewer", PAD, 8, Theme.TEXT);
        String title;
        if (view == null) {
            title = LootModule.INSTANCE.canAsk() ? "Look at a block, chest or mob and press Look at crosshair, or use "
                    + "/m0loot table <name>." : "The server does not have this mod, so loot tables cannot be read.";
            list.setRows(List.of());
            list.setEmptyText(title);
        } else {
            LootPayloads.ReplyPayload reply = view.reply();
            title = reply.kind() + ": " + reply.tableId() + (view.table().type().isEmpty() ? ""
                    : "  (" + LootAnalysis.shorten(view.table().type()) + ")");
            context.text(this.font, ThemeDraw.fit(this.font, title, this.width - 2 * PAD), PAD, listTop - 34,
                    Theme.ACCENT_TEXT);
            String note = !status.isEmpty() ? status : reply.message();
            if (!note.isEmpty()) {
                context.text(this.font, ThemeDraw.fit(this.font, note, this.width - 2 * PAD), PAD, listTop - 23,
                        Theme.TEXT_MUTED);
            }
            if (view.expected().approximate() && showSimulation) {
                context.text(this.font, ThemeDraw.fit(this.font, "Expected is a guess where conditions, tags or "
                        + "enchantments apply; the rolls are the real thing.", this.width - 2 * PAD), PAD,
                        this.height - 12, Theme.TEXT_DIM);
            }
        }
        if (view != null && tableMode && !summary.isEmpty()) {
            context.text(this.font, summary, PAD, listTop - 12, Theme.TEXT);
        }
        int bodyHeight = Math.max(30, this.height - listTop - 16);
        if (view != null && tableMode) {
            table.setBounds(PAD, listTop, this.width - 2 * PAD, bodyHeight);
            table.extractRenderState(context, this.font, mouseX, mouseY);
        } else {
            list.setBounds(PAD, listTop, this.width - 2 * PAD, bodyHeight);
            list.extractRenderState(context, this.font, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        return super.mouseClicked(click, doubled) || (tableMode ? table.handleMouseClick(click.x(), click.y())
                : list.handleMouseClick(click.x(), click.y()));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        return (tableMode ? table.handleMouseScroll(mouseX, mouseY, verticalAmount)
                : list.handleMouseScroll(mouseX, mouseY, verticalAmount))
                || super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
    }
}
