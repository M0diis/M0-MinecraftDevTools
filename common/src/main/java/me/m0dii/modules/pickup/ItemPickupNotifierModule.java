package me.m0dii.modules.pickup;

import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.Module;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;

import java.util.*;

public class ItemPickupNotifierModule extends Module {

    public static final ItemPickupNotifierModule INSTANCE = new ItemPickupNotifierModule();

    private final Map<String, Integer> previousInventoryCounts = new HashMap<>();
    private final Deque<Popup> popups = new ArrayDeque<>();

    private boolean watching;

    private ItemPickupNotifierModule() {
        super("pickup_notifier", "Pick-up Notifier", true);
    }

    @Override
    protected void onUserEnabled() {
        me.m0dii.modules.hudcanvas.HudCanvasDataHandler.place(
                me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER, me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas);
    }

    @Override
    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "pickup_notifier"),
                (ctx, tick) -> me.m0dii.modules.hudcanvas.HudDim.run(
                        me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER,
                        me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultPickupNotifierCanvas, () -> onHudRender(ctx, tick))
        );
    }

    private void onEndTick(Minecraft client) {
        if (!isEnabled() || client == null || client.player == null) {
            previousInventoryCounts.clear();
            watching = false;
            popups.clear();
            return;
        }

        long now = System.currentTimeMillis();
        if (PickupFeedSettings.get().source != PickupFeedSettings.Source.INVENTORY) {
            previousInventoryCounts.clear();
            watching = false;
            pruneExpired(now);
            return;
        }

        Map<String, Integer> currentCounts = new HashMap<>();
        Map<String, ItemStack> samples = new HashMap<>();

        int invSize = client.player.getInventory().getContainerSize();
        for (int i = 0; i < invSize; i++) {
            ItemStack stack = client.player.getInventory().getItem(i);
            if (stack == null || stack.isEmpty()) {
                continue;
            }
            String key = stackKey(stack);
            currentCounts.merge(key, stack.getCount(), Integer::sum);
            samples.putIfAbsent(key, stack.copy());
        }

        // The first look only records what is there already.
        for (Map.Entry<String, Integer> entry : watching ? currentCounts.entrySet()
                : Set.<Map.Entry<String, Integer>>of()) {
            int prev = previousInventoryCounts.getOrDefault(entry.getKey(), 0);
            int delta = entry.getValue() - prev;
            if (delta > 0) {
                ItemStack sample = samples.get(entry.getKey());
                if (sample != null && !sample.isEmpty()) {
                    addPopup(sample, delta, now);
                }
            }
        }

        previousInventoryCounts.clear();
        previousInventoryCounts.putAll(currentCounts);
        watching = true;
        pruneExpired(now);
    }

    private void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || client == null || client.player == null || popups.isEmpty()) {
            return;
        }

        HudCanvasDataHandler.HudCanvasElement canvas = HudCanvasDataHandler.getMutableElement(
                HudCanvasDataHandler.ELEMENT_PICKUP_NOTIFIER,
                ItemPickupNotifierModule::defaultCanvasElement
        );
        if (!canvas.visible || !canvas.placed) {
            return;
        }

        long now = System.currentTimeMillis();
        pruneExpired(now);
        if (popups.isEmpty()) {
            return;
        }

        Font tr = client.font;
        float scale = Math.clamp(canvas.fontScale, 0.5f, 3.0f);
        int panelW = Math.max(120, canvas.width);
        int panelH = Math.max(40, canvas.height);
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        int panelX = resolvePanelX(canvas, panelW, screenW);
        int panelY = resolvePanelY(canvas, panelH, screenH);
        int pad = Math.max(0, canvas.padding);
        int lineH = Math.max(18, canvas.lineHeight);
        PickupFeedSettings.Data settings = PickupFeedSettings.get();

        if (canvas.drawBackground) {
            ctx.fill(panelX, panelY, panelX + panelW, panelY + panelH, canvas.backgroundColor);
        }
        if (canvas.drawBorder) {
            int border = canvas.borderColor;
            ctx.fill(panelX, panelY, panelX + panelW, panelY + 1, border);
            ctx.fill(panelX, panelY + panelH - 1, panelX + panelW, panelY + panelH, border);
            ctx.fill(panelX, panelY, panelX + 1, panelY + panelH, border);
            ctx.fill(panelX + panelW - 1, panelY, panelX + panelW, panelY + panelH, border);
        }

        int innerW = Math.max(1, panelW - (pad * 2));
        int innerH = Math.max(1, panelH - (pad * 2));
        int logicalInnerW = Math.max(1, (int) Math.floor(innerW / scale));
        int logicalInnerH = Math.max(1, (int) Math.floor(innerH / scale));
        int maxLines = Math.clamp(settings.maxLines, 1, Math.max(1, logicalInnerH / lineH));

        List<Popup> newestFirst = new ArrayList<>(popups);
        Collections.reverse(newestFirst);
        List<Popup> drawList = newestFirst.subList(0, Math.min(maxLines, newestFirst.size()));

        int rowCount = drawList.size();
        int offsetY = alignedTextY(canvas, logicalInnerH, rowCount * lineH);

        ctx.pose().pushMatrix();
        ctx.pose().scale(scale, scale);

        int baseX = Math.round(panelX / scale) + pad;
        int baseY = Math.round(panelY / scale) + pad + offsetY;
        int y = settings.direction == PickupFeedSettings.Direction.DOWN
                ? baseY
                : baseY + Math.max(0, (rowCount - 1) * lineH);
        // Rows slide towards the nearer side of the screen.
        boolean rightSide = panelX + panelW / 2 > screenW / 2;

        for (Popup popup : drawList) {
            drawRow(ctx, client, canvas, settings, popup, now, baseX, y, logicalInnerW, lineH, rightSide);
            y += (settings.direction == PickupFeedSettings.Direction.DOWN ? lineH : -lineH);
        }

        ctx.pose().popMatrix();
    }

    private void drawRow(GuiGraphicsExtractor ctx, Minecraft client, HudCanvasDataHandler.HudCanvasElement canvas,
                         PickupFeedSettings.Data settings, Popup popup, long now, int x, int y, int width, int lineH,
                         boolean rightSide) {
        Font font = client.font;
        PickupFeedSettings.Style style = settings.style;
        boolean compact = style == PickupFeedSettings.Style.COMPACT;
        boolean icon = settings.showIcon || compact;
        int iconPx = icon ? Math.max(8, Math.round(16.0f * settings.iconScale)) : 0;
        int iconSpace = icon ? iconPx + 4 : 0;

        int total = settings.showTotal && !popup.experience ? countInInventory(client, popup.stack) : -1;
        String name = compact || !settings.showName ? "" : popup.experience ? "Experience"
                : popup.stack.getHoverName().getString();
        String text = PickupText.line(name, popup.amount, total, settings.showCount || compact,
                settings.countAfterName);
        int textArea = Math.max(1, width - iconSpace - 6);
        text = trimTextToWidth(font, text, textArea);
        int contentW = iconSpace + font.width(text) + 6;

        float visibility = PickupText.visibility(now - popup.createdAtMs, now - popup.updatedAtMs, settings.durationMs);
        float alpha = settings.animation == PickupFeedSettings.Animation.NONE ? 1.0f : visibility;
        int slide = settings.animation == PickupFeedSettings.Animation.SLIDE
                ? Math.round((1.0f - visibility) * (contentW + 8)) * (rightSide ? 1 : -1) : 0;

        int free = Math.max(0, width - contentW);
        int rowX = x + slide + switch (canvas.horizontalAlign) {
            case CENTER -> free / 2;
            case RIGHT -> free;
            default -> 0;
        };
        int rarity = popup.experience ? 0xFF80FF20 : rarityColor(popup.stack);
        switch (style) {
            case CLASSIC -> ctx.fill(x + slide, y - 1, x + slide + width, y + lineH - 2,
                    withAlpha(0xAA000000, alpha * 0.45f));
            case CARD -> {
                ctx.fill(rowX, y - 1, rowX + contentW + 3, y + lineH - 2, withAlpha(0xD0101216, alpha));
                ctx.fill(rowX, y - 1, rowX + 2, y + lineH - 2, withAlpha(rarity, alpha));
                rowX += 3;
            }
            case COMPACT -> ctx.fill(rowX, y - 1, rowX + contentW, y + lineH - 2, withAlpha(0x66000000, alpha));
            case MINIMAL -> {
            }
        }

        // Item icons cannot be drawn translucent, so they leave once the row is nearly gone.
        if (icon && alpha > 0.15f) {
            int iconY = y + Math.max(0, (lineH - iconPx) / 2) - 1;
            float iconScale = iconPx / 16.0f;
            ctx.pose().pushMatrix();
            ctx.pose().translate(rowX + 2, iconY);
            ctx.pose().scale(iconScale, iconScale);
            ctx.item(popup.stack, 0, 0);
            ctx.pose().popMatrix();
        }
        boolean colored = settings.rarityColors && (popup.experience || popup.stack.getRarity() != Rarity.COMMON);
        int color = withAlpha(colored ? rarity : canvas.textColor, alpha);
        // Text with an alpha of nearly zero is drawn opaque by the game.
        if ((color >>> 24) > 8) {
            ctx.text(font, text, rowX + iconSpace + 3, y + (lineH - 10) / 2, color,
                    style == PickupFeedSettings.Style.MINIMAL);
        }
    }

    private static int rarityColor(ItemStack stack) {
        return switch (stack.getRarity()) {
            case UNCOMMON -> 0xFFFFFF55;
            case RARE -> 0xFF55FFFF;
            case EPIC -> 0xFFFF55FF;
            default -> 0xFFAAAAAA;
        };
    }

    private static int countInInventory(Minecraft client, ItemStack wanted) {
        int count = 0;
        for (int i = 0; i < client.player.getInventory().getContainerSize(); i++) {
            ItemStack stack = client.player.getInventory().getItem(i);
            if (ItemStack.isSameItem(stack, wanted)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    /** Called for every "entity picked up" packet; only the player's own pickups count. */
    public void onPickup(ClientboundTakeItemEntityPacket packet) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || client.player == null || client.level == null
                || packet.getPlayerId() != client.player.getId()
                || PickupFeedSettings.get().source != PickupFeedSettings.Source.PICKUPS) {
            return;
        }
        Entity entity = client.level.getEntity(packet.getItemId());
        long now = System.currentTimeMillis();
        if (entity instanceof ItemEntity item) {
            addPopup(item.getItem(), packet.getAmount(), now);
        } else if (entity instanceof AbstractArrow arrow) {
            addPopup(arrow.getPickupItemStackOrigin(), packet.getAmount(), now);
        } else if (entity instanceof ExperienceOrb orb && PickupFeedSettings.get().showExperience
                && orb.getValue() > 0) {
            add(new ItemStack(Items.EXPERIENCE_BOTTLE), orb.getValue(), true, now);
        }
    }

    private void addPopup(ItemStack stack, int amount, long now) {
        if (stack.isEmpty() || PickupFeedSettings.get().hiddenItems.contains(itemId(stack))) {
            return;
        }
        add(stack, amount, false, now);
    }

    private void add(ItemStack stack, int amount, boolean experience, long now) {
        PickupFeedSettings.Data settings = PickupFeedSettings.get();
        Minecraft client = Minecraft.getInstance();
        if (settings.hideInCreative && client.player != null && client.player.hasInfiniteMaterials()) {
            return;
        }
        long createdAt = now;
        int sum = amount;
        if (settings.combine) {
            for (Iterator<Popup> iterator = popups.iterator(); iterator.hasNext(); ) {
                Popup old = iterator.next();
                if (old.experience == experience && ItemStack.isSameItemSameComponents(old.stack, stack)) {
                    // The row moves to the newest end without sliding in again.
                    createdAt = old.createdAtMs;
                    sum += old.amount;
                    iterator.remove();
                    break;
                }
            }
        }
        popups.addLast(new Popup(stack.copyWithCount(1), sum, experience, createdAt, now));
        while (popups.size() > settings.maxLines) {
            popups.removeFirst();
        }
    }

    /** The amounts currently shown, oldest first. */
    public List<Integer> shownAmounts() {
        return popups.stream().map(Popup::amount).toList();
    }

    /** Adds the item to the hidden list, or removes it when it is there already. Returns whether it is hidden now. */
    public static boolean toggleHidden(ItemStack stack) {
        String id = itemId(stack);
        boolean hide = !PickupFeedSettings.get().hiddenItems.contains(id);
        PickupFeedSettings.updateAndSave(() -> {
            List<String> hidden = PickupFeedSettings.get().hiddenItems;
            hidden.remove(id);
            if (hide) {
                hidden.add(id);
            }
        });
        return hide;
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private void pruneExpired(long now) {
        int lifetimeMs = PickupFeedSettings.get().durationMs;
        popups.removeIf(popup -> now - popup.updatedAtMs > lifetimeMs);
    }

    private static String stackKey(ItemStack stack) {
        ItemStack normalized = stack.copy();
        if (normalized.isDamageableItem()) {
            normalized.setDamageValue(0);
        }
        String id = BuiltInRegistries.ITEM.getKey(normalized.getItem()).toString();
        return id + "|" + normalized.getComponents();
    }

    private static int withAlpha(int argb, float alphaFactor) {
        int alpha = (argb >>> 24) & 0xFF;
        int outAlpha = Math.clamp((int) Math.floor(alpha * alphaFactor), 0, 255);
        return (argb & 0x00FFFFFF) | (outAlpha << 24);
    }

    private static HudCanvasDataHandler.HudCanvasElement defaultCanvasElement() {
        HudCanvasDataHandler.HudCanvasElement e = new HudCanvasDataHandler.HudCanvasElement();
        e.anchor = HudCanvasDataHandler.HudCanvasElement.Anchor.BOTTOM_RIGHT;
        e.horizontalAlign = HudCanvasDataHandler.HudCanvasElement.HorizontalAlign.LEFT;
        e.verticalAlign = HudCanvasDataHandler.HudCanvasElement.VerticalAlign.BOTTOM;
        e.x = 12;
        e.y = 12;
        e.width = 220;
        e.height = 110;
        e.padding = 4;
        e.lineHeight = 18;
        e.fontScale = 1.0f;
        e.backgroundColor = 0x88000000;
        e.textColor = 0xFFFFFFFF;
        e.borderColor = 0xFFFFFFFF;
        e.drawBackground = true;
        e.drawBorder = false;
        e.visible = true;
        return e;
    }

    private static int resolvePanelX(HudCanvasDataHandler.HudCanvasElement canvas, int panelW, int screenW) {
        return switch (canvas.anchor) {
            case TOP_CENTER, MIDDLE_CENTER, BOTTOM_CENTER ->
                    Math.clamp((screenW - panelW) / 2 + canvas.x, 0, Math.max(0, screenW - panelW));
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT ->
                    Math.clamp(screenW - panelW - canvas.x, 0, Math.max(0, screenW - panelW));
            default -> Math.clamp(canvas.x, 0, Math.max(0, screenW - panelW));
        };
    }

    private static int resolvePanelY(HudCanvasDataHandler.HudCanvasElement canvas, int panelH, int screenH) {
        return switch (canvas.anchor) {
            case MIDDLE_LEFT, MIDDLE_CENTER, MIDDLE_RIGHT ->
                    Math.clamp((screenH - panelH) / 2 + canvas.y, 0, Math.max(0, screenH - panelH));
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT ->
                    Math.clamp(screenH - panelH - canvas.y, 0, Math.max(0, screenH - panelH));
            default -> Math.clamp(canvas.y, 0, Math.max(0, screenH - panelH));
        };
    }

    private static int alignedTextY(HudCanvasDataHandler.HudCanvasElement canvas, int logicalInnerH, int textBlockHeight) {
        return switch (canvas.verticalAlign) {
            case CENTER -> Math.max(0, (logicalInnerH - textBlockHeight) / 2);
            case BOTTOM -> Math.max(0, logicalInnerH - textBlockHeight);
            default -> 0;
        };
    }

    private static String trimTextToWidth(Font tr, String raw, int maxWidth) {
        String text = raw == null ? "" : raw;
        if (maxWidth <= 0 || tr.width(text) <= maxWidth) {
            return text;
        }
        String ellipsis = "...";
        int keep = text.length();
        while (keep > 0 && tr.width(text.substring(0, keep) + ellipsis) > maxWidth) {
            keep--;
        }
        return keep <= 0 ? ellipsis : text.substring(0, keep) + ellipsis;
    }

    private record Popup(ItemStack stack, int amount, boolean experience, long createdAtMs, long updatedAtMs) {
    }
}

