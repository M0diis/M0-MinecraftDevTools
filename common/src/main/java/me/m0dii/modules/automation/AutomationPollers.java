package me.m0dii.modules.automation;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Events the game does not announce, found by looking every few ticks: items gained or lost, entities that come
 * into range and keys that go down. Each is only looked for while an enabled rule listens for it.
 */
public final class AutomationPollers {
    private static final int INVENTORY_EVERY = 4;
    private static final int ENTITY_EVERY = 10;
    private static final double ENTITY_RANGE = 32.0D;
    private static final int MAX_ENTITY_EVENTS = 5;

    private final AutomationEngine engine;
    private final Consumer<AutomationEvent> emit;

    private Map<String, Integer> lastCounts;
    private final Map<String, String> itemNames = new HashMap<>();
    private final Set<Integer> seenEntities = new HashSet<>();
    private final Map<String, Integer> keyCodes = new LinkedHashMap<>();
    private final Set<Integer> keysDown = new HashSet<>();

    AutomationPollers(AutomationEngine engine, Consumer<AutomationEvent> emit) {
        this.engine = engine;
        this.emit = emit;
        for (Field field : InputConstants.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == int.class && field.getName().startsWith("KEY_")) {
                try {
                    String name = field.getName().substring(4).toLowerCase(Locale.ROOT);
                    if (!name.equals("unknown") && !name.equals("last")) {
                        this.keyCodes.putIfAbsent(name, field.getInt(null));
                    }
                } catch (IllegalAccessException ignored) {
                    // skip fields that cannot be read
                }
            }
        }
    }

    /** Names of the keys a Key pressed rule can listen for. */
    public static java.util.List<String> keyNames() {
        java.util.List<String> names = new java.util.ArrayList<>();
        for (Field field : InputConstants.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == int.class && field.getName().startsWith("KEY_")) {
                String name = field.getName().substring(4).toLowerCase(Locale.ROOT);
                if (!name.equals("unknown") && !name.equals("last") && !names.contains(name)) {
                    names.add(name);
                }
            }
        }
        return names;
    }

    /** Forgets what was seen, e.g. after leaving a world, so the next world starts from a clean baseline. */
    void reset() {
        this.lastCounts = null;
        this.seenEntities.clear();
        this.keysDown.clear();
    }

    void tick(Minecraft client, long clientTick) {
        LocalPlayer player = client.player;
        if (player == null || client.level == null) {
            return;
        }
        long now = System.currentTimeMillis();
        boolean gained = engine.hasEnabledRules(AutomationEventType.ITEM_GAINED);
        boolean lost = engine.hasEnabledRules(AutomationEventType.ITEM_LOST);
        if ((gained || lost) && clientTick % INVENTORY_EVERY == 0) {
            pollInventory(player, now, clientTick, gained, lost);
        } else if (!gained && !lost) {
            this.lastCounts = null;
        }
        if (clientTick % ENTITY_EVERY == 0) {
            if (engine.hasEnabledRules(AutomationEventType.ENTITY_NEARBY)) {
                pollEntities(client, player, now, clientTick);
            } else {
                this.seenEntities.clear();
            }
        }
        if (engine.hasEnabledRules(AutomationEventType.KEY_PRESSED) && client.gui.screen() == null) {
            pollKeys(now, clientTick);
        } else {
            this.keysDown.clear();
        }
    }

    private void pollInventory(LocalPlayer player, long now, long tick, boolean gained, boolean lost) {
        Map<String, Integer> counts = new HashMap<>();
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            counts.merge(id, stack.getCount(), Integer::sum);
            this.itemNames.putIfAbsent(id, stack.getHoverName().getString());
        }
        Map<String, Integer> before = this.lastCounts;
        this.lastCounts = counts;
        if (before == null) {
            return;
        }
        Set<String> ids = new HashSet<>(counts.keySet());
        ids.addAll(before.keySet());
        for (String id : ids) {
            int now2 = counts.getOrDefault(id, 0);
            int was = before.getOrDefault(id, 0);
            if (now2 == was) {
                continue;
            }
            boolean up = now2 > was;
            if (up && !gained || !up && !lost) {
                continue;
            }
            Map<String, Object> attributes = new LinkedHashMap<>();
            attributes.put("itemId", id);
            attributes.put("itemName", this.itemNames.getOrDefault(id, id));
            attributes.put("count", now2);
            attributes.put("delta", now2 - was);
            this.emit.accept(new AutomationEvent(up ? AutomationEventType.ITEM_GAINED : AutomationEventType.ITEM_LOST, now, tick, attributes));
        }
    }

    private void pollEntities(Minecraft client, LocalPlayer player, long now, long tick) {
        Set<Integer> inRange = new HashSet<>();
        int sent = 0;
        for (Entity entity : client.level.getEntities(player, player.getBoundingBox().inflate(ENTITY_RANGE))) {
            double distance = Math.sqrt(entity.distanceToSqr(player));
            if (distance > ENTITY_RANGE) {
                continue;
            }
            inRange.add(entity.getId());
            if (this.seenEntities.contains(entity.getId()) || sent >= MAX_ENTITY_EVENTS) {
                continue;
            }
            sent++;
            this.seenEntities.add(entity.getId());
            Map<String, Object> attributes = new LinkedHashMap<>();
            attributes.put("entityType", BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString());
            attributes.put("name", entity.getName().getString());
            attributes.put("distance", Math.round(distance * 10.0D) / 10.0D);
            attributes.put("x", entity.getX());
            attributes.put("y", entity.getY());
            attributes.put("z", entity.getZ());
            attributes.put("hostile", entity instanceof Enemy);
            attributes.put("player", entity instanceof Player);
            this.emit.accept(new AutomationEvent(AutomationEventType.ENTITY_NEARBY, now, tick, attributes));
        }
        this.seenEntities.retainAll(inRange);
    }

    private void pollKeys(long now, long tick) {
        for (Map.Entry<String, Integer> key : this.keyCodes.entrySet()) {
            int code = key.getValue();
            boolean down = InputConstants.isKeyDown(code);
            if (down && this.keysDown.add(code)) {
                Map<String, Object> attributes = new LinkedHashMap<>();
                attributes.put("key", key.getKey());
                attributes.put("keyCode", code);
                this.emit.accept(new AutomationEvent(AutomationEventType.KEY_PRESSED, now, tick, attributes));
            } else if (!down) {
                this.keysDown.remove(code);
            }
        }
    }
}
