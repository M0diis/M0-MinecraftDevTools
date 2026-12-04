package me.m0dii.modules.macros;

import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Item components as placeholders: {@code {hand.enchants}}, {@code {armor.helmet.lore}}, {@code {offhand.rarity}},
 * {@code {hotbar.3.enchant:sharpness}}. A slot is {@code hand}, {@code offhand}, {@code armor.helmet|chestplate|
 * leggings|boots}, {@code hotbar.1-9} or {@code slot.0-40}; the property follows, with an optional {@code :argument}.
 */
public final class ItemComponentPlaceholderProvider implements MacroPlaceholderProvider {
    private static final ItemComponentPlaceholderProvider INSTANCE = new ItemComponentPlaceholderProvider();

    private static final List<String> SLOTS = List.of("hand", "offhand", "armor.helmet", "armor.chestplate", "armor.leggings", "armor.boots");
    private static final List<String> PROPERTIES = List.of(
            "enchants", "enchants.nl", "enchants.count", "enchant:sharpness", "enchanted", "stored_enchants",
            "lore", "lore.nl", "lore.count", "lore:1", "name", "rarity", "unbreakable", "repair_cost",
            "durability_percent", "custom_model_data", "dyed_color", "trim", "potion",
            "components", "has:enchantments", "component:custom_name", "tooltip", "tooltip.nl");

    private ItemComponentPlaceholderProvider() {
    }

    public static void register() {
        MacroPlaceholders.registerProvider(INSTANCE);
    }

    @Override
    public String getProviderId() {
        return "item_components";
    }

    @Override
    public List<String> getPlaceholderDocs() {
        return List.of(
                "[Item components]  (slots: hand, offhand, armor.helmet|chestplate|leggings|boots, hotbar.1-9, slot.0-40)",
                "{hand.enchants} {hand.enchants.nl} {hand.enchants.count}  enchantments as text, one per line, or counted",
                "{hand.enchant:sharpness}  level of one enchantment (0 when missing); {hand.enchanted} true/false",
                "{hand.stored_enchants}  enchantments stored in an enchanted book",
                "{hand.lore} {hand.lore.nl} {hand.lore.count} {hand.lore:1}  lore lines (joined with |, per line, count, Nth)",
                "{hand.name}  custom name only (empty when none); {hand.item} is the shown name",
                "{hand.rarity} {hand.unbreakable} {hand.repair_cost} {hand.durability_percent}",
                "{hand.custom_model_data} {hand.dyed_color} {hand.trim} {hand.potion}",
                "{hand.components}  every component the item carries; {hand.has:enchantments} true/false",
                "{hand.component:custom_name}  the raw value of any component by id",
                "{hand.tooltip} {hand.tooltip.nl}  the tooltip lines as shown in the inventory",
                "{armor.helmet.enchants} {armor.chestplate.lore} {offhand.rarity} {hotbar.3.enchant:efficiency} {slot.10.enchants}");
    }

    @Override
    public List<String> getKnownPlaceholderTokens() {
        List<String> tokens = new ArrayList<>();
        for (String slot : SLOTS) {
            for (String property : PROPERTIES) {
                tokens.add(slot + "." + property);
            }
        }
        tokens.add("hotbar.1.enchants");
        tokens.add("slot.0.enchants");
        return tokens;
    }

    @Override
    public String resolvePlaceholder(String token, Minecraft client, Player player, boolean canvasMode) {
        if (player == null) {
            return null;
        }
        String slot = null;
        String rest = null;
        for (String candidate : SLOTS) {
            if (token.startsWith(candidate + ".")) {
                slot = candidate;
                rest = token.substring(candidate.length() + 1);
                break;
            }
        }
        if (slot == null) {
            String[] parts = token.split("\\.", 3);
            if (parts.length == 3 && (parts[0].equals("hotbar") || parts[0].equals("slot"))) {
                slot = parts[0] + "." + parts[1];
                rest = parts[2];
            } else {
                return null;
            }
        }
        ItemStack stack = stackFor(slot, player);
        if (stack == null) {
            return null;
        }
        String property = rest;
        String arg = "";
        int colon = rest.indexOf(':');
        if (colon > 0) {
            property = rest.substring(0, colon);
            arg = rest.substring(colon + 1).trim();
        }
        return property(stack, property, arg, client, player);
    }

    private static ItemStack stackFor(String slot, Player player) {
        return switch (slot) {
            case "hand" -> player.getMainHandItem();
            case "offhand" -> player.getOffhandItem();
            case "armor.helmet" -> player.getItemBySlot(EquipmentSlot.HEAD);
            case "armor.chestplate" -> player.getItemBySlot(EquipmentSlot.CHEST);
            case "armor.leggings" -> player.getItemBySlot(EquipmentSlot.LEGS);
            case "armor.boots" -> player.getItemBySlot(EquipmentSlot.FEET);
            default -> {
                String[] parts = slot.split("\\.");
                try {
                    int n = Integer.parseInt(parts[1]);
                    int index = parts[0].equals("hotbar") ? n - 1 : n;
                    int max = parts[0].equals("hotbar") ? 8 : player.getInventory().getContainerSize() - 1;
                    yield index >= 0 && index <= max ? player.getInventory().getItem(index) : null;
                } catch (NumberFormatException e) {
                    yield null;
                }
            }
        };
    }

    private static String property(ItemStack stack, String property, String arg, Minecraft client, Player player) {
        if (stack.isEmpty()) {
            return switch (property) {
                case "enchanted", "unbreakable" -> "false";
                case "enchants.count", "lore.count", "repair_cost", "durability_percent" -> "0";
                case "has" -> "false";
                default -> "";
            };
        }
        return switch (property) {
            case "enchants" -> String.join(", ", enchantNames(stack.get(DataComponents.ENCHANTMENTS)));
            case "enchants.nl" -> String.join("\n", enchantNames(stack.get(DataComponents.ENCHANTMENTS)));
            case "enchants.count" -> Integer.toString(count(stack.get(DataComponents.ENCHANTMENTS)));
            case "enchanted" -> Boolean.toString(count(stack.get(DataComponents.ENCHANTMENTS)) > 0);
            case "enchant" -> Integer.toString(level(stack.get(DataComponents.ENCHANTMENTS), arg));
            case "stored_enchants" -> String.join(", ", enchantNames(stack.get(DataComponents.STORED_ENCHANTMENTS)));
            case "lore" -> {
                List<String> lines = loreLines(stack);
                if (arg.isEmpty()) {
                    yield String.join(" | ", lines);
                }
                try {
                    int n = Integer.parseInt(arg);
                    yield n >= 1 && n <= lines.size() ? lines.get(n - 1) : "";
                } catch (NumberFormatException e) {
                    yield "";
                }
            }
            case "lore.nl" -> String.join("\n", loreLines(stack));
            case "lore.count" -> Integer.toString(loreLines(stack).size());
            case "name" -> {
                Component custom = stack.get(DataComponents.CUSTOM_NAME);
                yield custom == null ? "" : custom.getString();
            }
            case "rarity" -> stack.getRarity().getSerializedName();
            case "unbreakable" -> Boolean.toString(stack.has(DataComponents.UNBREAKABLE));
            case "repair_cost" -> {
                Integer cost = stack.get(DataComponents.REPAIR_COST);
                yield Integer.toString(cost == null ? 0 : cost);
            }
            case "durability_percent" -> stack.getMaxDamage() <= 0 ? "100"
                    : Integer.toString(Math.round(100.0F * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage()));
            case "custom_model_data" -> {
                var data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
                if (data == null) {
                    yield "";
                }
                Float f = data.getFloat(0);
                yield f != null ? stripZero(f) : data.getString(0) == null ? "" : data.getString(0);
            }
            case "dyed_color" -> {
                var dye = stack.get(DataComponents.DYED_COLOR);
                yield dye == null ? "" : String.format(Locale.ROOT, "#%06X", dye.rgb() & 0xFFFFFF);
            }
            case "trim" -> {
                var trim = stack.get(DataComponents.TRIM);
                yield trim == null ? "" : holderId(trim.pattern()) + " / " + holderId(trim.material());
            }
            case "potion" -> {
                var contents = stack.get(DataComponents.POTION_CONTENTS);
                yield contents == null || contents.potion().isEmpty() ? "" : holderId(contents.potion().get());
            }
            case "components" -> {
                List<String> ids = new ArrayList<>();
                for (DataComponentType<?> type : stack.getComponents().keySet()) {
                    Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
                    ids.add(id == null ? type.toString() : id.getPath());
                }
                yield String.join(", ", ids);
            }
            case "has" -> {
                DataComponentType<?> type = componentType(arg);
                yield Boolean.toString(type != null && stack.has(type));
            }
            case "component" -> {
                DataComponentType<?> type = componentType(arg);
                Object value = type == null ? null : stack.get(type);
                yield value == null ? "" : value instanceof Component c ? c.getString() : String.valueOf(value);
            }
            case "tooltip", "tooltip.nl" -> {
                List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(client.level), player, TooltipFlag.NORMAL);
                List<String> text = new ArrayList<>();
                for (Component line : lines) {
                    text.add(line.getString());
                }
                yield String.join(property.equals("tooltip") ? " | " : "\n", text);
            }
            default -> null;
        };
    }

    private static String stripZero(float f) {
        return f == Math.rint(f) ? Integer.toString((int) f) : Float.toString(f);
    }

    private static DataComponentType<?> componentType(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        Identifier parsed = Identifier.tryParse(id.contains(":") ? id.toLowerCase(Locale.ROOT) : "minecraft:" + id.toLowerCase(Locale.ROOT));
        return parsed == null ? null : BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(parsed);
    }

    private static int count(ItemEnchantments enchantments) {
        return enchantments == null ? 0 : enchantments.size();
    }

    private static List<String> enchantNames(ItemEnchantments enchantments) {
        List<String> out = new ArrayList<>();
        if (enchantments != null) {
            for (var entry : enchantments.entrySet()) {
                out.add(Enchantment.getFullname(entry.getKey(), entry.getIntValue()).getString());
            }
        }
        return out;
    }

    private static int level(ItemEnchantments enchantments, String wanted) {
        if (enchantments == null || wanted.isBlank()) {
            return 0;
        }
        String w = wanted.toLowerCase(Locale.ROOT).replace("minecraft:", "");
        for (var entry : enchantments.entrySet()) {
            String id = holderId(entry.getKey()).replace("minecraft:", "");
            if (id.equals(w) || id.endsWith("/" + w)) {
                return entry.getIntValue();
            }
        }
        return 0;
    }

    private static List<String> loreLines(ItemStack stack) {
        ItemLore lore = stack.get(DataComponents.LORE);
        List<String> out = new ArrayList<>();
        if (lore != null) {
            for (Component line : lore.lines()) {
                out.add(line.getString());
            }
        }
        return out;
    }

    private static String holderId(Holder<?> holder) {
        return holder.unwrapKey().map(key -> key.identifier().toString()).orElse("unknown");
    }
}
