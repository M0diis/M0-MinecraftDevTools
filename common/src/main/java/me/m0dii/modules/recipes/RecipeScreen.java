package me.m0dii.modules.recipes;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.gui.theme.Theme;
import me.m0dii.gui.theme.ThemeDraw;
import me.m0dii.gui.theme.ThemedScreen;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.*;

/**
 * Every item on the left; how the picked one is made, or what it is used in, on the right. Clicking any item in a
 * recipe opens that item, Backspace goes back.
 */
public class RecipeScreen extends Screen implements ThemedScreen {
    private static final int CELL = 18;
    private static final int TOP = 46;
    private static String lastSearch = "";
    private static @Nullable Item lastItem;

    private final @Nullable Screen parent;
    private RecipeBook book;
    private List<Item> items = List.of();
    private @Nullable Item selected;
    private boolean uses;
    private final Deque<Item> history = new ArrayDeque<>();
    private int itemScroll;
    private int recipeScroll;
    /** The stack under the mouse in this frame. */
    private ItemStack hovered = ItemStack.EMPTY;

    public RecipeScreen(@Nullable Screen parent) {
        this(parent, lastItem, false);
    }

    public RecipeScreen(@Nullable Screen parent, @Nullable Item item, boolean uses) {
        super(Component.literal("Recipes"));
        this.parent = parent;
        this.selected = item;
        this.uses = uses;
    }

    public @Nullable Item selectedItem() {
        return selected;
    }

    /** How many recipes the current item and tab have. */
    public int recipeCount() {
        return selected == null ? 0 : recipes().size();
    }

    private int listWidth() {
        return Math.clamp(this.width / 3 / CELL, 5, 11) * CELL;
    }

    private int columns() {
        return listWidth() / CELL;
    }

    private int rows() {
        return Math.max(1, (this.height - TOP - 22) / CELL);
    }

    private int detailLeft() {
        return 12 + listWidth() + 12;
    }

    @Override
    protected void init() {
        book = RecipeBook.load(this.minecraft);
        EditBox search = new EditBox(this.font, 12, 22, listWidth(), 18, Component.literal("Search items"));
        search.setHint(Component.literal("Search items"));
        search.setValue(lastSearch);
        search.setResponder(text -> {
            lastSearch = text;
            filter();
        });
        this.addRenderableWidget(search);
        this.setFocused(search);
        filter();
    }

    private void filter() {
        String[] words = lastSearch.strip().toLowerCase(Locale.ROOT).split("\\s+");
        items = BuiltInRegistries.ITEM.stream()
                .filter(item -> item != Items.AIR)
                .filter(item -> {
                    String text = (new ItemStack(item).getHoverName().getString() + " "
                            + BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', ' ')).toLowerCase(Locale.ROOT);
                    return Arrays.stream(words).allMatch(text::contains);
                })
                .toList();
        itemScroll = 0;
    }

    private List<RecipeBook.Entry> recipes() {
        return uses ? book.usedIn(selected) : book.madeBy(selected);
    }

    private void open(Item item, boolean asUses) {
        if (selected != null && selected != item) {
            history.push(selected);
        }
        selected = item;
        lastItem = item;
        uses = asUses;
        recipeScroll = 0;
    }

    private void slot(GuiGraphicsExtractor context, ItemStack stack, int x, int y, int mouseX, int mouseY) {
        boolean over = mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
        context.fill(x, y, x + CELL - 1, y + CELL - 1, over ? Theme.SURFACE_HOVER : Theme.SURFACE_PRESSED);
        if (!stack.isEmpty()) {
            context.item(stack, x, y);
            context.itemDecorations(this.font, stack, x, y);
            if (over) {
                hovered = stack;
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
        context.fill(0, 0, this.width, this.height, Theme.SCRIM);
        hovered = ItemStack.EMPTY;
        context.text(this.font, "Recipes", 12, 8, Theme.TEXT, false);
        renderItems(context, mouseX, mouseY);
        renderRecipes(context, mouseX, mouseY);
        context.text(this.font, ThemeDraw.fit(this.font,
                "Click: how it is made · Right-click: what it is used in · Backspace: back · Esc: close",
                this.width - 24), 12, this.height - 14, Theme.TEXT_DIM, false);
        super.extractRenderState(context, mouseX, mouseY, delta);
        if (!hovered.isEmpty()) {
            context.setTooltipForNextFrame(this.font, hovered, mouseX, mouseY);
        }
    }

    private void renderItems(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        ThemeDraw.card(context, 10, TOP - 2, listWidth() + 4, rows() * CELL + 4);
        itemScroll = Math.clamp(itemScroll, 0, Math.max(0, (items.size() + columns() - 1) / columns() - rows()));
        for (int i = 0; i < rows() * columns() && i + itemScroll * columns() < items.size(); i++) {
            Item item = items.get(i + itemScroll * columns());
            int x = 12 + i % columns() * CELL;
            int y = TOP + i / columns() * CELL;
            slot(context, new ItemStack(item), x, y, mouseX, mouseY);
            if (item == selected) {
                context.fill(x, y + CELL - 2, x + CELL - 1, y + CELL - 1, Theme.ACCENT);
            }
        }
    }

    private int cardHeight(RecipeBook.Entry entry) {
        return (entry.inputs().size() + entry.width() - 1) / entry.width() * CELL + 8;
    }

    private void renderRecipes(GuiGraphicsExtractor context, int mouseX, int mouseY) {
        int left = detailLeft();
        int right = this.width - 12;
        ThemeDraw.card(context, left - 2, 20, right - left + 4, this.height - 40);
        if (selected == null) {
            context.text(this.font, "Pick an item.", left + 6, 28, Theme.TEXT_DIM, false);
            return;
        }
        slot(context, new ItemStack(selected), left + 2, 23, mouseX, mouseY);
        context.text(this.font, ThemeDraw.fit(this.font, new ItemStack(selected).getHoverName().getString(),
                right - left - 30), left + 24, 28, Theme.TEXT, false);
        tab(context, left + 2, "Made by " + book.madeBy(selected).size(), !uses, mouseX, mouseY);
        tab(context, left + 94, "Used in " + book.usedIn(selected).size(), uses, mouseX, mouseY);
        List<RecipeBook.Entry> recipes = recipes();
        int top = 64;
        if (recipes.isEmpty()) {
            context.text(this.font, uses ? "Nothing known uses this." : "No known recipe makes this.",
                    left + 6, top, Theme.TEXT_MUTED, false);
        }
        if (!book.complete()) {
            context.text(this.font, ThemeDraw.fit(this.font, "On a server only your unlocked recipes are known.",
                    right - left - 12), left + 6, this.height - 32, Theme.WARNING, false);
        }
        recipeScroll = Math.clamp(recipeScroll, 0, Math.max(0, recipes.size() - 1));
        int drawn = 0;
        int y = top;
        int bottom = this.height - (book.complete() ? 22 : 34);
        long turn = System.currentTimeMillis() / 1000;
        for (int r = recipeScroll; r < recipes.size() && y + cardHeight(recipes.get(r)) <= bottom; r++) {
            RecipeBook.Entry entry = recipes.get(r);
            slot(context, entry.station(), left + 4, y, mouseX, mouseY);
            int gridLeft = left + 28;
            for (int i = 0; i < entry.inputs().size(); i++) {
                List<ItemStack> options = entry.inputs().get(i);
                // Places that accept several items (any planks) show them in turn.
                ItemStack shown = options.isEmpty() ? ItemStack.EMPTY : options.get((int) (turn % options.size()));
                slot(context, shown, gridLeft + i % entry.width() * CELL, y + i / entry.width() * CELL,
                        mouseX, mouseY);
            }
            int arrow = gridLeft + Math.max(3, entry.width()) * CELL + 6;
            context.text(this.font, "→", arrow, y + 5, Theme.TEXT_MUTED, false);
            slot(context, entry.result(), arrow + 14, y, mouseX, mouseY);
            y += cardHeight(entry);
            context.fill(left + 4, y - 4, right - 4, y - 3, Theme.BORDER);
            drawn++;
        }
        if (recipeScroll > 0 || recipeScroll + drawn < recipes.size()) {
            String more = (recipeScroll + 1) + "-" + (recipeScroll + drawn) + " of " + recipes.size() + " (scroll)";
            context.text(this.font, more, right - 6 - this.font.width(more), 50, Theme.TEXT_DIM, false);
        }
    }

    private void tab(GuiGraphicsExtractor context, int x, String label, boolean active, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX < x + 88 && mouseY >= 44 && mouseY < 58;
        ThemeDraw.box(context, x, 44, 88, 14, active ? Theme.ACCENT : hover ? Theme.SURFACE_HOVER : Theme.SURFACE_PRESSED);
        context.text(this.font, label, x + 6, 47, Theme.TEXT, false);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (!hovered.isEmpty()) {
            open(hovered.getItem(), click.button() == InputConstants.MOUSE_BUTTON_RIGHT);
            return true;
        }
        if (selected != null && click.y() >= 44 && click.y() < 58) {
            int x = (int) click.x() - detailLeft() - 2;
            if (x >= 0 && x < 88 || x >= 92 && x < 180) {
                uses = x >= 92;
                recipeScroll = 0;
                return true;
            }
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        int step = (int) Math.signum(vertical);
        if (mouseX < detailLeft()) {
            itemScroll -= step * 3;
        } else {
            recipeScroll -= step;
        }
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        // With text in the search box, Backspace edits it instead.
        if (event.input() == InputConstants.KEY_BACKSPACE && lastSearch.isEmpty()) {
            if (!history.isEmpty()) {
                selected = history.pop();
                lastItem = selected;
                recipeScroll = 0;
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void onClose() {
        this.minecraft.gui.setScreen(parent);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
