package me.m0dii.modules.nbthud;

import lombok.Getter;
import lombok.Setter;
import me.m0dii.modules.Toggleable;
import me.m0dii.modules.hudcanvas.HudCanvasDataHandler;
import me.m0dii.utils.NbtExtractors;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import me.m0dii.utils.ModConfig;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.ArrayList;
import java.util.List;

public class NBTInfoHudRenderer implements Toggleable {

    @Getter
    @Setter
    private boolean enabled = false;

    public void onHudRender(GuiGraphicsExtractor ctx, DeltaTracker tickCounter) {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || !enabled) {
            return;
        }

        List<String> lines = getInfoLines();
        if (lines.isEmpty()) {
            return;
        }

        HudCanvasDataHandler.HudCanvasElement canvas = HudCanvasDataHandler.getMutableElement(
                HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR,
                NBTInfoHudRenderer::defaultCanvasElement
        );
        if (!canvas.visible || !canvas.placed) {
            return;
        }

        Font tr = client.font;

        float scale = Math.clamp(canvas.fontScale, 0.25f, 5.0f);
        int panelW = Math.max(40, canvas.width);
        int panelH = Math.max(20, canvas.height);
        int screenW = client.getWindow().getGuiScaledWidth();
        int screenH = client.getWindow().getGuiScaledHeight();
        int startX = resolvePanelX(canvas, panelW, screenW);
        int startY = resolvePanelY(canvas, panelH, screenH);
        int lineH = Math.max(6, canvas.lineHeight);
        int padding = Math.max(0, canvas.padding);

        int innerW = Math.max(1, panelW - (padding * 2));
        int logicalInnerW = Math.max(1, (int) Math.floor(innerW / scale));
        int logicalInnerH = Math.max(1, (int) Math.floor(Math.max(1, panelH - (padding * 2)) / scale));
        int maxLines = Math.max(1, logicalInnerH / lineH);

        List<String> drawLines = new ArrayList<>();
        drawLines.add(trimTextToWidth(tr, "Inspector", logicalInnerW));
        for (String s : lines) {
            if (drawLines.size() >= maxLines) {
                break;
            }
            drawLines.add(trimTextToWidth(tr, s, logicalInnerW));
        }

        if (canvas.drawBackground) {
            ctx.fill(startX, startY, startX + panelW, startY + panelH, canvas.backgroundColor);
        }
        if (canvas.drawBorder) {
            int x2 = startX + panelW;
            int y2 = startY + panelH;
            ctx.fill(startX, startY, x2, startY + 1, canvas.borderColor);
            ctx.fill(startX, y2 - 1, x2, y2, canvas.borderColor);
            ctx.fill(startX, startY, startX + 1, y2, canvas.borderColor);
            ctx.fill(x2 - 1, startY, x2, y2, canvas.borderColor);
        }

        int textBlockHeight = drawLines.size() * lineH;
        int textLogicalX = alignedTextX(canvas, tr, drawLines, logicalInnerW);
        int textLogicalY = alignedTextY(canvas, logicalInnerH, textBlockHeight);

        ctx.pose().pushMatrix();
        ctx.pose().scale(scale, scale);

        int logicalX = Math.round(startX / scale) + padding + textLogicalX;
        int logicalY = Math.round(startY / scale) + padding + textLogicalY;
        int y = logicalY;
        for (String s : drawLines) {
            ctx.text(tr, s, logicalX, y, canvas.textColor, false);
            y += lineH;
        }
        ctx.pose().popMatrix();
    }

    private static String trimTextToWidth(Font tr, String raw, int maxWidth) {
        String text = raw == null ? "" : raw;
        if (maxWidth <= 0 || tr.width(text) <= maxWidth) {
            return text;
        }
        final String ellipsis = "...";
        int keep = text.length();
        while (keep > 0 && tr.width(text.substring(0, keep) + ellipsis) > maxWidth) {
            keep--;
        }
        return keep <= 0 ? ellipsis : text.substring(0, keep) + ellipsis;
    }

    private static HudCanvasDataHandler.HudCanvasElement defaultCanvasElement() {
        HudCanvasDataHandler.HudCanvasElement e = new HudCanvasDataHandler.HudCanvasElement();
        e.x = 8;
        e.y = 8;
        e.width = 260;
        e.height = 120;
        e.fontScale = 1.0f;
        e.lineHeight = 9;
        e.padding = 4;
        e.backgroundColor = 0x88000000;
        e.textColor = 0xFFE0E0E0;
        e.borderColor = 0xFFFFFFFF;
        e.drawBackground = true;
        e.drawBorder = false;
        e.visible = true;
        e.anchor = HudCanvasDataHandler.HudCanvasElement.Anchor.TOP_LEFT;
        e.horizontalAlign = HudCanvasDataHandler.HudCanvasElement.HorizontalAlign.LEFT;
        e.verticalAlign = HudCanvasDataHandler.HudCanvasElement.VerticalAlign.TOP;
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

    private static int alignedTextX(HudCanvasDataHandler.HudCanvasElement canvas, Font tr, List<String> lines, int logicalInnerW) {
        if (canvas.horizontalAlign == HudCanvasDataHandler.HudCanvasElement.HorizontalAlign.LEFT) {
            return 0;
        }
        int maxLineWidth = 0;
        for (String line : lines) {
            maxLineWidth = Math.max(maxLineWidth, tr.width(line));
        }
        return switch (canvas.horizontalAlign) {
            case CENTER -> Math.max(0, (logicalInnerW - maxLineWidth) / 2);
            case RIGHT -> Math.max(0, logicalInnerW - maxLineWidth);
            default -> 0;
        };
    }

    private static int alignedTextY(HudCanvasDataHandler.HudCanvasElement canvas, int logicalInnerH, int textBlockHeight) {
        return switch (canvas.verticalAlign) {
            case CENTER -> Math.max(0, (logicalInnerH - textBlockHeight) / 2);
            case BOTTOM -> Math.max(0, logicalInnerH - textBlockHeight);
            default -> 0;
        };
    }

    private static List<String> getInfoLines() {
        List<String> lines = new ArrayList<>();

        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null || client.level == null) {
            return List.of();
        }

        HitResult hit = client.hitResult;
        if (hit == null || hit.getType() == HitResult.Type.MISS) {
            return List.of();
        }

        if (hit instanceof BlockHitResult blockHit) {
            var pos = blockHit.getBlockPos();
            BlockState state = client.level.getBlockState(pos);
            var block = state.getBlock();
            var biome = client.level.getBiome(pos).getRegisteredName();
            int blockLight = client.level.getBrightness(LightLayer.BLOCK, pos);
            int skyLight = client.level.getBrightness(LightLayer.SKY, pos);
            int totalLight = client.level.getMaxLocalRawBrightness(pos);
            int power = client.level.getBestNeighborSignal(pos);

            lines.add("§f" + block.getName().getString());
            if (ModConfig.nbtInspectorBlockInfo) {
                lines.add("§7Pos: §f" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ());
                lines.add("§7Light: §e" + totalLight + " §7(B:" + blockLight + " S:" + skyLight + ")");
                lines.add("§7Biome: §a" + biome);
                if (power > 0) {
                    lines.add("§7Power: §c" + power);
                }
            }

            // Show block states/properties
            var properties = state.getProperties();
            if (ModConfig.nbtInspectorStates && !properties.isEmpty()) {
                lines.add("§7States: §b" + properties.size());
                for (var property : properties) {
                    String propertyName = property.getName();
                    String propertyValue = getPropertyValueAsString(state, property);
                    lines.add(" §8- §7" + propertyName + ": §b" + propertyValue);
                }
            }

            // data for containers, crops, etc. can be added here
            if (state.hasBlockEntity()) {
                var blockEntity = client.level.getBlockEntity(pos);
                if (blockEntity != null) {
                    var nbt = blockEntity.saveWithoutMetadata(client.level.registryAccess());
                    if (!nbt.isEmpty()) {
                        addTagLines(lines, nbt, 16);
                    }
                }
            }
        }

        if (hit instanceof EntityHitResult entityHit) {
            var entity = entityHit.getEntity();
            String entityName = entity.getName().getString();
            String entityType = entity.getType().toString();
            if (entityType.contains(":")) {
                entityType = entityType.substring(entityType.lastIndexOf(":") + 1);
            }
            lines.add("§f" + entityName);
            if (ModConfig.nbtInspectorEntityInfo) {
                lines.add("§7Type: §b" + entityType);
                lines.add("§7UUID: §8" + entity.getStringUUID());
                if (entity instanceof net.minecraft.world.entity.LivingEntity living) {
                    lines.add("§7Health: §c" + String.format("%.1f", living.getHealth()) + "/" + String.format("%.1f", living.getMaxHealth()));
                }
            }

            CompoundTag entityNbt = NbtExtractors.extractEntityNbt(entity);
            if (entityNbt != null && !entityNbt.isEmpty()) {
                addTagLines(lines, entityNbt, 14);
            }
        }

        return lines;
    }

    /** Container contents first (slot, count, item), then the other tags in a readable form. */
    private static void addTagLines(List<String> lines, CompoundTag nbt, int maxTags) {
        for (String key : List.of("Items", "items")) {
            if (ModConfig.nbtInspectorItems && nbt.get(key) instanceof ListTag items && !items.isEmpty()) {
                lines.add("§7Items: §e" + items.size());
                int shown = 0;
                for (Tag entry : items) {
                    if (shown++ >= 27) {
                        lines.add(" §8- ...");
                        break;
                    }
                    if (entry instanceof CompoundTag item) {
                        String id = item.getString("id").orElse("?");
                        int count = item.getInt("count").orElse(item.getByte("Count").map(Byte::intValue).orElse(1));
                        int slot = item.getInt("Slot").orElse(item.getByte("Slot").map(Byte::intValue).orElse(-1));
                        lines.add(" §8- §7" + (slot >= 0 ? "#" + slot + " " : "") + "§f" + count + " x " + shortId(id)
                                + componentsHint(item));
                    }
                }
            }
        }
        if (!ModConfig.nbtInspectorNbt) {
            return;
        }
        lines.add("§7NBT: §e" + nbt.size() + " tags");
        int count = 0;
        for (String key : nbt.keySet()) {
            if ((key.equalsIgnoreCase("items") && ModConfig.nbtInspectorItems)) {
                continue;
            }
            if (count++ >= maxTags) {
                lines.add(" §8- ...");
                break;
            }
            lines.add(" §8- §7" + key + ": §f" + describe(nbt.get(key)));
        }
    }

    private static String shortId(String id) {
        return id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    private static String componentsHint(CompoundTag item) {
        if (item.get("components") instanceof CompoundTag components && !components.isEmpty()) {
            return " §8(" + String.join(", ", components.keySet().stream().map(NBTInfoHudRenderer::shortId).toList()) + ")";
        }
        return "";
    }

    /** A tag as short readable text; compounds and lists are summarised instead of dumped. */
    private static String describe(Tag tag) {
        if (tag == null) {
            return "";
        }
        if (tag instanceof StringTag string) {
            return string.value();
        }
        if (tag instanceof CompoundTag compound) {
            if (compound.isEmpty()) {
                return "{}";
            }
            return "{" + String.join(", ", compound.keySet().stream().limit(4).toList())
                    + (compound.size() > 4 ? ", +" + (compound.size() - 4) : "") + "}";
        }
        if (tag instanceof ListTag list) {
            return list.isEmpty() ? "[]" : "[" + list.size() + " entries]";
        }
        return tag.toString();
    }

    @SuppressWarnings("unchecked")
    private static <T extends Comparable<T>> String getPropertyValueAsString(BlockState state, Property<?> property) {
        Property<T> typedProperty = (Property<T>) property;
        T value = state.getValue(typedProperty);
        return typedProperty.getName(value);
    }


}
