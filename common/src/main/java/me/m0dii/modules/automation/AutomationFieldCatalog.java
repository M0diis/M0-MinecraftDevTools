package me.m0dii.modules.automation;

import me.m0dii.modules.macros.MacroPlaceholders;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class AutomationFieldCatalog {
    public record FieldOption(String key, String label, String description) {
    }

    private static final List<FieldOption> EVENT_META_FIELDS = List.of(
            field("type", "Event Type", "The automation event type name."),
            field("timestampMs", "Timestamp", "Unix timestamp in milliseconds."),
            field("clientTick", "Client Tick", "Client tick counter when the event fired.")
    );

    private static final Map<AutomationEventType, List<FieldOption>> EVENT_FILTER_FIELDS = new EnumMap<>(AutomationEventType.class);
    private static final Map<AutomationEventType, List<FieldOption>> EVENT_CONDITION_FIELDS = new EnumMap<>(AutomationEventType.class);
    private static final Map<AutomationRule.ConditionSource, List<FieldOption>> SNAPSHOT_FIELDS = new EnumMap<>(AutomationRule.ConditionSource.class);

    static {
        EVENT_FILTER_FIELDS.put(AutomationEventType.TICK_INTERVAL, join(EVENT_META_FIELDS, List.of(
                field("intervalTicks", "Tick Interval", "Virtual helper that matches every N client ticks."),
                field("tick", "Tick Counter", "Current client tick counter."),
                field("worldLoaded", "World Loaded", "True when a world is loaded."),
                field("playerLoaded", "Player Loaded", "True when the player entity exists."),
                field("screen", "Screen", "Current screen class name."),
                field("screenPresent", "Screen Present", "True when any screen is open."),
                field("dimension", "Dimension", "Current world dimension id."),
                field("worldTime", "World Time", "Current world time.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.PLAYER_MOVE, join(EVENT_META_FIELDS, List.of(
                field("fromX", "From X", "Previous player X position."),
                field("fromY", "From Y", "Previous player Y position."),
                field("fromZ", "From Z", "Previous player Z position."),
                field("toX", "To X", "Current player X position."),
                field("toY", "To Y", "Current player Y position."),
                field("toZ", "To Z", "Current player Z position."),
                field("deltaX", "Delta X", "Movement delta on the X axis."),
                field("deltaY", "Delta Y", "Movement delta on the Y axis."),
                field("deltaZ", "Delta Z", "Movement delta on the Z axis."),
                field("distance", "Distance", "Total movement distance for this event.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.WORLD_JOIN, join(EVENT_META_FIELDS, List.of(
                field("dimension", "Dimension", "Dimension id for the joined world."),
                field("playerName", "Player Name", "Client player display name.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.WORLD_LEAVE, join(EVENT_META_FIELDS, List.of(
                field("fromDimension", "From Dimension", "Dimension id from the world that was left."),
                field("playerName", "Player Name", "Last known client player display name before leaving."),
                field("fromX", "From X", "Last known player X position before leaving the world."),
                field("fromY", "From Y", "Last known player Y position before leaving the world."),
                field("fromZ", "From Z", "Last known player Z position before leaving the world.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.DIMENSION_CHANGE, join(EVENT_META_FIELDS, List.of(
                field("fromDimension", "From Dimension", "Previous dimension id."),
                field("toDimension", "To Dimension", "New dimension id.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.CHAT_RECEIVED_REGEX, join(EVENT_META_FIELDS, List.of(
                field("message", "Message", "Rendered chat message text."),
                field("messageLength", "Message Length", "Rendered chat message length."),
                field("group0", "Regex Match", "Whole text matched by the last REGEX filter/condition. Use {event.group0} in actions."),
                field("group1", "Regex Group 1", "First capture group of the last matching REGEX. Use {event.group1}; named groups are {event.group.<name>}."),
                field("group2", "Regex Group 2", "Second capture group of the last matching REGEX.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.SCREEN_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromScreen", "From Screen", "Previous screen class name."),
                field("toScreen", "To Screen", "New screen class name."),
                field("fromScreenPresent", "From Screen Present", "True when a screen was open before the change."),
                field("toScreenPresent", "To Screen Present", "True when a screen is open after the change.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.WEATHER_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromRaining", "From Raining", "True if it was raining before the weather change."),
                field("toRaining", "To Raining", "True if it is raining after the weather change."),
                field("fromThundering", "From Thundering", "True if it was thundering before the weather change."),
                field("toThundering", "To Thundering", "True if it is thundering after the weather change."),
                field("startedRaining", "Started Raining", "True when rain started during this change."),
                field("stoppedRaining", "Stopped Raining", "True when rain stopped during this change."),
                field("startedThundering", "Started Thundering", "True when thunder started during this change."),
                field("stoppedThundering", "Stopped Thundering", "True when thunder stopped during this change.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.HOTBAR_SLOT_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromSlot", "From Slot", "Previous hotbar slot index."),
                field("toSlot", "To Slot", "New hotbar slot index.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.HELD_ITEM_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromItemId", "From Item Id", "Previous main-hand item id."),
                field("toItemId", "To Item Id", "New main-hand item id."),
                field("fromItemName", "From Item Name", "Previous main-hand item display name."),
                field("toItemName", "To Item Name", "New main-hand item display name.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.PLAYER_HEALTH_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromHealth", "From Health", "Previous player health."),
                field("toHealth", "To Health", "New player health."),
                field("deltaHealth", "Delta Health", "Health change amount.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.PLAYER_FOOD_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromFood", "From Food", "Previous hunger level."),
                field("toFood", "To Food", "New hunger level."),
                field("deltaFood", "Delta Food", "Food level change amount.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.PLAYER_LEVEL_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("fromLevel", "From Level", "Previous experience level."),
                field("toLevel", "To Level", "New experience level."),
                field("deltaLevel", "Delta Level", "Experience level change amount."),
                field("fromProgress", "From Progress", "Previous experience progress to next level."),
                field("toProgress", "To Progress", "New experience progress to next level."),
                field("deltaProgress", "Delta Progress", "Experience progress change amount.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.PLAYER_DEATH, join(EVENT_META_FIELDS, List.of(
                field("health", "Health", "Health value at the time of death."),
                field("food", "Food", "Hunger level at the time of death."),
                field("dimension", "Dimension", "Dimension id where the death happened."),
                field("x", "X", "Player X position at death."),
                field("y", "Y", "Player Y position at death."),
                field("z", "Z", "Player Z position at death.")
        )));

        EVENT_FILTER_FIELDS.put(AutomationEventType.AT_TIME, join(EVENT_META_FIELDS, List.of(
                field("time", "Time", "Wall-clock time as HH:mm:ss."),
                field("hour", "Hour", "Hour of the day, 0-23."),
                field("minute", "Minute", "Minute, 0-59."),
                field("second", "Second", "Second, 0-59."),
                field("dayOfWeek", "Day Of Week", "mon, tue, wed, thu, fri, sat or sun."),
                field("dayOfMonth", "Day Of Month", "1-31."),
                field("month", "Month", "1-12."),
                field("year", "Year", "Four digit year.")
        )));

        EVENT_FILTER_FIELDS.put(AutomationEventType.VARIABLE_CHANGED, join(EVENT_META_FIELDS, List.of(
                field("name", "Variable Name", "Name of the variable that changed."),
                field("oldValue", "Old Value", "Value before the change (empty when it was new)."),
                field("value", "New Value", "Value after the change (empty when it was removed).")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.ITEM_GAINED, join(EVENT_META_FIELDS, List.of(
                field("itemId", "Item Id", "Item that increased, e.g. minecraft:diamond."),
                field("itemName", "Item Name", "Display name of the item."),
                field("count", "Count Now", "How many of the item the inventory holds now."),
                field("delta", "Change", "How many were gained.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.ITEM_LOST, join(EVENT_META_FIELDS, List.of(
                field("itemId", "Item Id", "Item that decreased, e.g. minecraft:arrow."),
                field("itemName", "Item Name", "Display name of the item."),
                field("count", "Count Now", "How many of the item the inventory holds now."),
                field("delta", "Change", "How many were lost (negative).")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.ENTITY_NEARBY, join(EVENT_META_FIELDS, List.of(
                field("entityType", "Entity Type", "Entity id, e.g. minecraft:creeper."),
                field("name", "Name", "Display name of the entity."),
                field("distance", "Distance", "Blocks from you (within 32)."),
                field("hostile", "Hostile", "True for monsters."),
                field("player", "Player", "True when it is another player."),
                field("x", "X", "Entity X position."),
                field("y", "Y", "Entity Y position."),
                field("z", "Z", "Entity Z position.")
        )));
        EVENT_FILTER_FIELDS.put(AutomationEventType.KEY_PRESSED, join(EVENT_META_FIELDS, List.of(
                field("key", "Key", "Key name, e.g. g, f6, space (only while no screen is open)."),
                field("keyCode", "Key Code", "Numeric key code.")
        )));

        EVENT_CONDITION_FIELDS.put(AutomationEventType.TICK_INTERVAL, join(EVENT_META_FIELDS, List.of(
                field("tick", "Tick Counter", "Current client tick counter."),
                field("worldLoaded", "World Loaded", "True when a world is loaded."),
                field("playerLoaded", "Player Loaded", "True when the player entity exists."),
                field("screen", "Screen", "Current screen class name."),
                field("screenPresent", "Screen Present", "True when any screen is open."),
                field("dimension", "Dimension", "Current world dimension id."),
                field("worldTime", "World Time", "Current world time.")
        )));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.AT_TIME, EVENT_FILTER_FIELDS.get(AutomationEventType.AT_TIME));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.VARIABLE_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.VARIABLE_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.ITEM_GAINED, EVENT_FILTER_FIELDS.get(AutomationEventType.ITEM_GAINED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.ITEM_LOST, EVENT_FILTER_FIELDS.get(AutomationEventType.ITEM_LOST));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.ENTITY_NEARBY, EVENT_FILTER_FIELDS.get(AutomationEventType.ENTITY_NEARBY));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.KEY_PRESSED, EVENT_FILTER_FIELDS.get(AutomationEventType.KEY_PRESSED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.PLAYER_MOVE, EVENT_FILTER_FIELDS.get(AutomationEventType.PLAYER_MOVE));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.WORLD_JOIN, EVENT_FILTER_FIELDS.get(AutomationEventType.WORLD_JOIN));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.WORLD_LEAVE, EVENT_FILTER_FIELDS.get(AutomationEventType.WORLD_LEAVE));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.DIMENSION_CHANGE, EVENT_FILTER_FIELDS.get(AutomationEventType.DIMENSION_CHANGE));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.CHAT_RECEIVED_REGEX, EVENT_FILTER_FIELDS.get(AutomationEventType.CHAT_RECEIVED_REGEX));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.SCREEN_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.SCREEN_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.WEATHER_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.WEATHER_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.HOTBAR_SLOT_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.HOTBAR_SLOT_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.HELD_ITEM_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.HELD_ITEM_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.PLAYER_LEVEL_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.PLAYER_LEVEL_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.PLAYER_HEALTH_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.PLAYER_HEALTH_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.PLAYER_FOOD_CHANGED, EVENT_FILTER_FIELDS.get(AutomationEventType.PLAYER_FOOD_CHANGED));
        EVENT_CONDITION_FIELDS.put(AutomationEventType.PLAYER_DEATH, EVENT_FILTER_FIELDS.get(AutomationEventType.PLAYER_DEATH));

        SNAPSHOT_FIELDS.put(AutomationRule.ConditionSource.CLIENT, List.of(
                field("connected", "Connected", "True when both player and world exist."),
                field("screen", "Screen", "Current screen class name."),
                field("screenPresent", "Screen Present", "True when any screen is open."),
                field("paused", "Paused", "True when the client is paused."),
                field("worldLoaded", "World Loaded", "True when a world is loaded."),
                field("playerLoaded", "Player Loaded", "True when the player entity exists.")
        ));
        SNAPSHOT_FIELDS.put(AutomationRule.ConditionSource.PLAYER, List.of(
                field("name", "Name", "Player display name."),
                field("x", "X", "Current player X position."),
                field("y", "Y", "Current player Y position."),
                field("z", "Z", "Current player Z position."),
                field("health", "Health", "Current player health."),
                field("maxHealth", "Max Health", "Player max health."),
                field("food", "Food", "Current hunger level."),
                field("sneaking", "Sneaking", "True when the player is sneaking."),
                field("sprinting", "Sprinting", "True when the player is sprinting."),
                field("dimension", "Dimension", "Current dimension id."),
                field("hotbarSlot", "Hotbar Slot", "Current selected hotbar slot."),
                field("mainHandItemId", "Main Hand Item Id", "Current main-hand item id."),
                field("mainHandItemName", "Main Hand Item Name", "Current main-hand item display name."),
                field("experienceLevel", "Experience Level", "Current player experience level."),
                field("experienceProgress", "Experience Progress", "Current progress toward the next experience level."),
                field("alive", "Alive", "True when the player is alive."),
                field("blockBelow", "Block Below", "Block id under the player's feet, e.g. minecraft:grass_block."),
                field("blockAtFeet", "Block At Feet", "Block id the player's feet are in (water, air, ...)."),
                field("lookingAtBlock", "Looking At Block", "Block id of the block the crosshair points at (missing if none).")
        ));
        SNAPSHOT_FIELDS.put(AutomationRule.ConditionSource.WORLD, List.of(
                field("dimension", "Dimension", "Current dimension id."),
                field("time", "Time", "Current world time."),
                field("raining", "Raining", "True when it is raining."),
                field("thundering", "Thundering", "True when it is thundering.")
        ));
    }

    private AutomationFieldCatalog() {
    }

    public static @NotNull List<FieldOption> eventFilterFields(@Nullable AutomationEventType eventType) {
        if (eventType == null) {
            return List.of();
        }
        return EVENT_FILTER_FIELDS.getOrDefault(eventType, List.of());
    }

    public static @NotNull List<FieldOption> conditionFields(@Nullable AutomationRule.ConditionSource source,
                                                             @Nullable AutomationEventType eventType) {
        if (source == null) {
            return List.of();
        }
        if (source == AutomationRule.ConditionSource.EVENT) {
            return eventType == null ? EVENT_META_FIELDS : EVENT_CONDITION_FIELDS.getOrDefault(eventType, EVENT_META_FIELDS);
        }
        if (source == AutomationRule.ConditionSource.PLACEHOLDER) {
            return placeholderFields();
        }
        return SNAPSHOT_FIELDS.getOrDefault(source, List.of());
    }

    public static @Nullable FieldOption findEventFilterField(@Nullable AutomationEventType eventType, @Nullable String key) {
        return find(eventFilterFields(eventType), key);
    }

    public static @Nullable FieldOption findConditionField(@Nullable AutomationRule.ConditionSource source,
                                                           @Nullable AutomationEventType eventType,
                                                           @Nullable String key) {
        return find(conditionFields(source, eventType), key);
    }

    private static @Nullable FieldOption find(List<FieldOption> options, @Nullable String key) {
        if (key == null || key.isBlank()) {
            return null;
        }
        String normalizedKey = normalizeKey(key);
        for (FieldOption option : options) {
            if (Objects.equals(option.key(), normalizedKey)) {
                return option;
            }
        }
        return null;
    }

    private static @NotNull FieldOption field(String key, String label, String description) {
        return new FieldOption(key, label, description);
    }

    private static String normalizeKey(String raw) {
        String value = raw.trim();
        if (value.startsWith("{") && value.endsWith("}") && value.length() > 2) {
            return value.substring(1, value.length() - 1).trim();
        }
        return value;
    }

    private static @NotNull List<FieldOption> placeholderFields() {
        List<String> tokens = MacroPlaceholders.getKnownPlaceholderTokens();
        java.util.ArrayList<FieldOption> options = new java.util.ArrayList<>(tokens.size());
        for (String token : tokens) {
            if (token == null || token.isBlank()) {
                continue;
            }
            String cleaned = token.trim();
            options.add(field(cleaned, cleaned, "Macro placeholder token, evaluated as {" + cleaned + "} against current client state."));
        }
        return List.copyOf(options);
    }

    private static @NotNull List<FieldOption> join(List<FieldOption> left, List<FieldOption> right) {
        java.util.ArrayList<FieldOption> joined = new java.util.ArrayList<>(left.size() + right.size());
        joined.addAll(left);
        joined.addAll(right);
        return List.copyOf(joined);
    }
}
