package me.m0dii.modules.automation;

public enum AutomationEventType {
    TICK_INTERVAL,
    PLAYER_MOVE,
    WORLD_JOIN,
    WORLD_LEAVE,
    DIMENSION_CHANGE,
    CHAT_RECEIVED_REGEX,
    SCREEN_CHANGED,
    WEATHER_CHANGED,
    HOTBAR_SLOT_CHANGED,
    HELD_ITEM_CHANGED,
    PLAYER_LEVEL_CHANGED,
    PLAYER_HEALTH_CHANGED,
    PLAYER_FOOD_CHANGED,
    PLAYER_DEATH,
    /** Fires at wall-clock times given by a cron-style schedule on the rule. */
    AT_TIME,
    /** A user variable was set, changed or removed (fields: name, oldValue, value). */
    VARIABLE_CHANGED,
    /** The inventory holds more of an item than before (fields: itemId, itemName, count, delta). */
    ITEM_GAINED,
    /** The inventory holds less of an item than before (fields: itemId, itemName, count, delta). */
    ITEM_LOST,
    /** An entity came within range (fields: entityType, name, distance, x, y, z, hostile, player). */
    ENTITY_NEARBY,
    /** A key went down while no screen was open (fields: key, keyCode). */
    KEY_PRESSED
}
