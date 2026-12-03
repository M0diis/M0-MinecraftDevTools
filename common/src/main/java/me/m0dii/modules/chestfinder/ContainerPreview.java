package me.m0dii.modules.chestfinder;

import me.m0dii.M0DevToolsClient;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Shows what a container held when you last opened it, while you look at it: the list from the chest finder's
 * memory, with the time of the last look. Where it appears, its style and the time format are settings.
 */
public final class ContainerPreview {
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.ENGLISH)
            .withZone(ZoneId.systemDefault());
    private static final int PAD = 4;
    private static final int ICON = 16;

    private ContainerPreview() {
    }

    public static void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "container_preview"),
                ContainerPreview::render);
    }

    private static void render(GuiGraphicsExtractor context, DeltaTracker tick) {
        ChestFinderModule settings = ChestFinderModule.INSTANCE;
        Minecraft client = Minecraft.getInstance();
        if (!settings.isEnabled() || !settings.isPreviewEnabled() || client.player == null || client.level == null
                || client.gui.screen() != null) {
            return;
        }
        if (settings.isPreviewOnlyWhenSneaking() && !client.player.isShiftKeyDown()) {
            return;
        }
        ContainerMemory.Entry entry = targeted(client);
        if (entry == null) {
            return;
        }
        draw(context, client, settings, entry);
    }

    /** The remembered contents of the container under the crosshair, if it is one and was seen before. */
    public static ContainerMemory.Entry targeted(Minecraft client) {
        if (!(client.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) {
            return null;
        }
        ClientLevel level = client.level;
        BlockPos pos = hit.getBlockPos();
        if (!(level.getBlockEntity(pos) instanceof Container)) {
            return null;
        }
        BlockPos partner = ChestFinderModule.partner(level, pos);
        if (partner != null && partner.asLong() < pos.asLong()) {
            pos = partner;
        }
        return ChestFinderModule.INSTANCE.memory().get(ChestFinderModule.dimension(), pos.asLong());
    }

    private static void draw(GuiGraphicsExtractor context, Minecraft client, ChestFinderModule settings,
                             ContainerMemory.Entry entry) {
        Font font = client.font;
        List<Map.Entry<String, Integer>> items = new ArrayList<>(entry.counts.entrySet());
        items.sort(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()));
        int rows = Math.clamp(settings.getPreviewMaxRows(), 3, 24);
        ChestFinderModule.PreviewStyle style = settings.getPreviewStyle();

        String title = entry.title == null || entry.title.isBlank() ? "Container" : entry.title;
        String time = timeText(entry.updatedMs, settings.getPreviewTime());
        String summary = items.isEmpty() ? "Empty" : entry.total() + " items, " + items.size() + " kinds";

        int columns = style == ChestFinderModule.PreviewStyle.GRID ? 5 : 1;
        int shown = style == ChestFinderModule.PreviewStyle.GRID ? Math.min(items.size(), rows * columns)
                : Math.min(items.size(), rows);
        int rowH = style == ChestFinderModule.PreviewStyle.COMPACT ? 10 : ICON + 1;
        int cell = ICON + 6;

        int width = Math.max(font.width(title), Math.max(font.width(summary), font.width(time)));
        if (style == ChestFinderModule.PreviewStyle.GRID) {
            width = Math.max(width, columns * cell);
        } else {
            for (int i = 0; i < shown; i++) {
                width = Math.max(width, rowTextWidth(font, entry, items.get(i), style));
            }
        }
        width += PAD * 2;
        int bodyH;
        if (style == ChestFinderModule.PreviewStyle.GRID) {
            bodyH = ((shown + columns - 1) / columns) * cell;
        } else {
            bodyH = shown * rowH;
        }
        int more = items.size() - shown;
        int height = PAD * 2 + 10 + (time.isEmpty() ? 0 : 10) + 10 + bodyH + (more > 0 ? 10 : 0) + 2;

        int[] at = place(client, settings.getPreviewPosition(), width, height);
        int x = at[0];
        int y = at[1];
        int alpha = Math.clamp(settings.getPreviewOpacity(), 20, 100) * 255 / 100;
        context.fill(x, y, x + width, y + height, alpha << 24);
        outline(context, x, y, width, height, 0xFF000000 | 0x4C7BD9);

        int ty = y + PAD;
        context.text(font, title, x + PAD, ty, 0xFFFFFFFF, true);
        ty += 10;
        if (!time.isEmpty()) {
            context.text(font, time, x + PAD, ty, 0xFFFFC040, false);
            ty += 10;
        }
        context.text(font, summary, x + PAD, ty, 0xFFA0A0A0, false);
        ty += 12;

        if (style == ChestFinderModule.PreviewStyle.GRID) {
            for (int i = 0; i < shown; i++) {
                int cx = x + PAD + (i % columns) * cell;
                int cy = ty + (i / columns) * cell;
                Map.Entry<String, Integer> item = items.get(i);
                context.item(stackOf(item.getKey()), cx + 1, cy + 1);
                String count = shortCount(item.getValue());
                context.text(font, count, cx + cell - 4 - font.width(count) + 3, cy + ICON - 5, 0xFFFFFFFF, true);
            }
        } else {
            for (int i = 0; i < shown; i++) {
                Map.Entry<String, Integer> item = items.get(i);
                int ry = ty + i * rowH;
                int textX = x + PAD;
                int textY = ry + (rowH - 8) / 2;
                if (style == ChestFinderModule.PreviewStyle.LIST) {
                    context.item(stackOf(item.getKey()), x + PAD, ry);
                    textX += ICON + 3;
                    textY = ry + 4;
                }
                context.text(font, rowText(entry, item), textX, textY, 0xFFE0E0E0, false);
            }
        }
        if (more > 0) {
            context.text(font, "+" + more + " more", x + PAD, ty + bodyH, 0xFF808080, false);
        }
    }

    private static int rowTextWidth(Font font, ContainerMemory.Entry entry, Map.Entry<String, Integer> item,
                                    ChestFinderModule.PreviewStyle style) {
        return font.width(rowText(entry, item)) + (style == ChestFinderModule.PreviewStyle.LIST ? ICON + 3 : 0);
    }

    private static String rowText(ContainerMemory.Entry entry, Map.Entry<String, Integer> item) {
        String name = entry.names.get(item.getKey());
        if (name == null || name.isBlank()) {
            String id = item.getKey();
            name = id.substring(id.indexOf(':') + 1).replace('_', ' ');
        }
        return item.getValue() + "x " + name;
    }

    private static String timeText(long updatedMs, ChestFinderModule.TimeFormat format) {
        String relative = relative(updatedMs);
        String clock = CLOCK.format(Instant.ofEpochMilli(updatedMs));
        return switch (format) {
            case HIDDEN -> "";
            case RELATIVE -> "Updated " + relative;
            case CLOCK -> "Updated " + clock;
            case BOTH -> "Updated " + relative + " (" + clock + ")";
        };
    }

    static String relative(long timeMs) {
        long minutes = Math.max(0, (System.currentTimeMillis() - timeMs) / 60_000L);
        if (minutes < 1) {
            return "just now";
        }
        if (minutes < 60) {
            return minutes + " min ago";
        }
        long hours = minutes / 60;
        return hours < 48 ? hours + " h ago" : (hours / 24) + " days ago";
    }

    private static int[] place(Minecraft client, ChestFinderModule.PreviewPosition position, int w, int h) {
        int sw = client.getWindow().getGuiScaledWidth();
        int sh = client.getWindow().getGuiScaledHeight();
        int margin = 6;
        return switch (position) {
            case NEAR_CROSSHAIR -> new int[]{Math.min(sw - w - margin, sw / 2 + 14), Math.clamp(sh / 2 - h / 2, margin, sh - h - margin)};
            case TOP_LEFT -> new int[]{margin, margin};
            case TOP_RIGHT -> new int[]{sw - w - margin, margin};
            case MIDDLE_LEFT -> new int[]{margin, (sh - h) / 2};
            case MIDDLE_RIGHT -> new int[]{sw - w - margin, (sh - h) / 2};
            case BOTTOM_LEFT -> new int[]{margin, sh - h - 40};
            case BOTTOM_RIGHT -> new int[]{sw - w - margin, sh - h - 40};
        };
    }

    private static void outline(GuiGraphicsExtractor context, int x, int y, int w, int h, int color) {
        context.fill(x, y, x + w, y + 1, color);
        context.fill(x, y + h - 1, x + w, y + h, color);
        context.fill(x, y, x + 1, y + h, color);
        context.fill(x + w - 1, y, x + w, y + h, color);
    }

    private static ItemStack stackOf(String itemId) {
        Identifier id = Identifier.tryParse(itemId);
        Item item = id == null ? Items.BARRIER : BuiltInRegistries.ITEM.getValue(id);
        return new ItemStack(item == null ? Items.BARRIER : item);
    }

    private static String shortCount(int count) {
        if (count >= 10_000) {
            return (count / 1000) + "k";
        }
        if (count >= 1000) {
            return String.format(Locale.ROOT, "%.1fk", count / 1000.0);
        }
        return Integer.toString(count);
    }
}
