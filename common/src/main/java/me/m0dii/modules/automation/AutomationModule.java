package me.m0dii.modules.automation;

import com.mojang.brigadier.CommandDispatcher;
import me.m0dii.ModInfo;
import me.m0dii.modules.clickgui.ModuleRegistry;
import me.m0dii.modules.macros.CommandMacros;
import me.m0dii.modules.macros.MacroPlaceholders;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.scripting.*;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.event.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

public final class AutomationModule {
    public static final AutomationModule INSTANCE = new AutomationModule();

    private final EventBus eventBus = EventBus.getInstance();
    private final AutomationEngine engine = new AutomationEngine(eventBus, new ActionExecutor(new ClientBridge()), new ClientContextSnapshotProvider());

    private long clientTickCounter = 0L;
    private final AutomationPollers pollers = new AutomationPollers(engine, this::emit);
    private boolean wasWorldLoaded = false;
    private @Nullable String lastDimensionId = null;
    private @Nullable Vec3 lastPlayerPos = null;
    private @Nullable String lastScreenName = null;
    private int lastHotbarSlot = -1;
    private @Nullable String lastHeldItemId = null;
    private @Nullable String lastHeldItemName = null;
    private @Nullable String lastPlayerName = null;
    private float lastHealth = Float.NaN;
    private int lastFood = Integer.MIN_VALUE;
    private int lastExperienceLevel = Integer.MIN_VALUE;
    private float lastExperienceProgress = Float.NaN;
    private @Nullable Boolean lastRaining = null;
    private @Nullable Boolean lastThundering = null;
    private @Nullable Boolean lastAlive = null;
    private @Nullable String lastChatMessage = null;
    private long lastChatAtMs = 0L;

    private AutomationModule() {
    }

    public void register() {
        try {
            ScriptStorage.ensureAutomationExamples();
            ScriptStorage.ensureExamples();
        } catch (Exception e) {
            ModInfo.LOGGER.warn("Failed to prepare automation example scripts: {}", e.getMessage());
        }
        engine.start();
        ClientCommandRegistrationCallback.EVENT.register(this::registerCommands);
        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    public AutomationEngine engine() {
        return engine;
    }

    public void openScreen(@Nullable Screen parent) {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(new me.m0dii.modules.macros.gui.AutomationEditorScreen(parent));
    }

    public void onChatMessage(@Nullable Component message) {
        if (message == null) {
            return;
        }

        String rendered = message.getString();
        long nowMs = System.currentTimeMillis();
        if (Objects.equals(rendered, lastChatMessage) && nowMs - lastChatAtMs < 50L) {
            return;
        }

        lastChatMessage = rendered;
        lastChatAtMs = nowMs;

        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("message", rendered);
        attributes.put("messageLength", rendered.length());
        emit(new AutomationEvent(AutomationEventType.CHAT_RECEIVED_REGEX, nowMs, clientTickCounter, attributes));
    }

    /** While set, events are handed here instead of to the rules (used to build dry-run events). */
    private java.util.function.Consumer<AutomationEvent> capture;

    private void emit(AutomationEvent event) {
        if (capture != null) {
            capture.accept(event);
        } else {
            eventBus.post(event);
        }
    }

    /**
     * Builds an example event of {@code type} from the current game state without running any rule.
     * {@code input} customises it where it makes sense (chat message, screen, dimension, item, slot, health, food).
     */
    public AutomationEvent sampleEvent(@NotNull AutomationEventType type, @Nullable String input) {
        String arg = input == null ? "" : input.trim();
        AutomationEvent[] captured = new AutomationEvent[1];
        capture = event -> captured[0] = event;
        try {
            switch (type) {
                case CHAT_RECEIVED_REGEX -> fireChatTest(arg.isEmpty() ? "test message" : arg);
                case TICK_INTERVAL -> fireTickTest();
                case PLAYER_MOVE -> firePlayerMoveTest();
                case WORLD_JOIN -> fireWorldJoinTest();
                case WORLD_LEAVE -> fireWorldLeaveTest();
                case DIMENSION_CHANGE -> fireDimensionChangeTest(arg.isEmpty() ? "minecraft:the_nether" : arg);
                case SCREEN_CHANGED -> fireScreenChangeTest(arg.isEmpty() ? "InventoryScreen" : arg);
                case WEATHER_CHANGED -> fireWeatherChangeTest(false, true, false, false);
                case HOTBAR_SLOT_CHANGED -> fireHotbarSlotChangeTest(parseInt(arg, 1));
                case HELD_ITEM_CHANGED -> fireHeldItemChangeTest(arg.isEmpty() ? "minecraft:diamond_sword" : arg);
                case PLAYER_LEVEL_CHANGED -> firePlayerLevelChangeTest(10, 11, 0.25F, 0.05F);
                case PLAYER_HEALTH_CHANGED -> firePlayerHealthChangeTest(20.0F, parseFloat(arg, 6.0F));
                case PLAYER_FOOD_CHANGED -> firePlayerFoodChangeTest(20, parseInt(arg, 6));
                case PLAYER_DEATH -> firePlayerDeathTest(0.0F);
                case AT_TIME -> fireTimeTest();
                case VARIABLE_CHANGED -> fireSample(type, Map.of("name", "counter", "oldValue", "1", "value", "2"));
                case ITEM_GAINED -> fireSample(type, Map.of("itemId", arg.isEmpty() ? "minecraft:diamond" : arg, "itemName", "Diamond", "count", 3, "delta", 1));
                case ITEM_LOST -> fireSample(type, Map.of("itemId", arg.isEmpty() ? "minecraft:diamond" : arg, "itemName", "Diamond", "count", 2, "delta", -1));
                case ENTITY_NEARBY -> fireSample(type, Map.of("entityType", arg.isEmpty() ? "minecraft:zombie" : arg, "name", "Zombie", "distance", 12.5, "x", 0.0, "y", 64.0, "z", 0.0, "hostile", true, "player", false));
                case KEY_PRESSED -> fireSample(type, Map.of("key", arg.isEmpty() ? "g" : arg, "keyCode", 0));
                default -> {
                    // unknown types produce no sample
                }
            }
        } finally {
            capture = null;
        }
        return captured[0] != null ? captured[0] : AutomationEvent.of(type, System.currentTimeMillis(), clientTickCounter);
    }

    private static int parseInt(String raw, int fallback) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static float parseFloat(String raw, float fallback) {
        try {
            return Float.parseFloat(raw);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public void fireTickTest() {
        long nowMs = System.currentTimeMillis();
        Map<String, Object> attributes = buildTickAttributes(Minecraft.getInstance());
        emit(new AutomationEvent(AutomationEventType.TICK_INTERVAL, nowMs, ++clientTickCounter, attributes));
    }

    private void fireSample(AutomationEventType type, Map<String, Object> attributes) {
        emit(new AutomationEvent(type, System.currentTimeMillis(), clientTickCounter, new LinkedHashMap<>(attributes)));
    }

    /** A sample clock event; marked synthetic so a rule's schedule does not have to match the current second. */
    public void fireTimeTest() {
        emit(new AutomationEvent(AutomationEventType.AT_TIME, System.currentTimeMillis(), clientTickCounter, timeAttributes(System.currentTimeMillis(), true)));
    }

    private static Map<String, Object> timeAttributes(long epochMs, boolean synthetic) {
        java.time.ZonedDateTime t = java.time.Instant.ofEpochMilli(epochMs).atZone(java.time.ZoneId.systemDefault());
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("time", String.format(java.util.Locale.ROOT, "%02d:%02d:%02d", t.getHour(), t.getMinute(), t.getSecond()));
        values.put("hour", t.getHour());
        values.put("minute", t.getMinute());
        values.put("second", t.getSecond());
        values.put("dayOfWeek", t.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH).toLowerCase(java.util.Locale.ROOT));
        values.put("dayOfMonth", t.getDayOfMonth());
        values.put("month", t.getMonthValue());
        values.put("year", t.getYear());
        values.put("synthetic", synthetic);
        return values;
    }

    public void firePlayerMoveTest() {
        Minecraft client = Minecraft.getInstance();
        Vec3 from = client.player == null ? new Vec3(0.0, 0.0, 0.0) : currentPosition(client.player);
        Vec3 to = from.add(1.0, 0.0, 0.0);
        postPlayerMoveEvent(from, to);
    }

    public void fireWorldJoinTest() {
        Minecraft client = Minecraft.getInstance();
        String dimension = currentDimensionId(client.level);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("dimension", dimension);
        attributes.put("playerName", client.player == null ? "" : client.player.getName().getString());
        emit(new AutomationEvent(AutomationEventType.WORLD_JOIN, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void fireDimensionChangeTest(@NotNull String toDimension) {
        Minecraft client = Minecraft.getInstance();
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromDimension", currentDimensionId(client.level));
        attributes.put("toDimension", toDimension);
        emit(new AutomationEvent(AutomationEventType.DIMENSION_CHANGE, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void fireWorldLeaveTest() {
        Minecraft client = Minecraft.getInstance();
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromDimension", currentDimensionId(client.level));
        attributes.put("playerName", client.player == null ? "" : client.player.getName().getString());
        attributes.put("fromX", client.player == null ? 0.0D : client.player.getX());
        attributes.put("fromY", client.player == null ? 0.0D : client.player.getY());
        attributes.put("fromZ", client.player == null ? 0.0D : client.player.getZ());
        emit(new AutomationEvent(AutomationEventType.WORLD_LEAVE, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void fireChatTest(@NotNull String message) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("message", message);
        attributes.put("messageLength", message.length());
        emit(new AutomationEvent(AutomationEventType.CHAT_RECEIVED_REGEX, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void fireScreenChangeTest(@NotNull String toScreen) {
        String fromScreen = currentScreenName(Minecraft.getInstance().gui.screen());
        emit(new AutomationEvent(
                AutomationEventType.SCREEN_CHANGED,
                System.currentTimeMillis(),
                clientTickCounter,
                screenChangeAttributes(fromScreen, toScreen)
        ));
    }

    public void fireWeatherChangeTest(boolean fromRaining, boolean toRaining, boolean fromThundering, boolean toThundering) {
        postWeatherChangedEvent(fromRaining, toRaining, fromThundering, toThundering);
    }

    public void fireHotbarSlotChangeTest(int toSlot) {
        Minecraft client = Minecraft.getInstance();
        int fromSlot = client.player == null ? 0 : client.player.getInventory().getSelectedSlot();
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromSlot", fromSlot);
        attributes.put("toSlot", Math.clamp(toSlot, 0, 8));
        emit(new AutomationEvent(AutomationEventType.HOTBAR_SLOT_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void fireHeldItemChangeTest(@NotNull String toItemId) {
        Minecraft client = Minecraft.getInstance();
        ItemStack stack = client.player == null ? ItemStack.EMPTY : client.player.getMainHandItem();
        String fromItemId = itemId(stack);
        String fromItemName = itemName(stack);
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromItemId", fromItemId);
        attributes.put("toItemId", toItemId);
        attributes.put("fromItemName", fromItemName);
        attributes.put("toItemName", displayNameFromItemId(toItemId));
        emit(new AutomationEvent(AutomationEventType.HELD_ITEM_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void firePlayerHealthChangeTest(float fromHealth, float toHealth) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromHealth", fromHealth);
        attributes.put("toHealth", toHealth);
        attributes.put("deltaHealth", toHealth - fromHealth);
        emit(new AutomationEvent(AutomationEventType.PLAYER_HEALTH_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void firePlayerFoodChangeTest(int fromFood, int toFood) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromFood", fromFood);
        attributes.put("toFood", toFood);
        attributes.put("deltaFood", toFood - fromFood);
        emit(new AutomationEvent(AutomationEventType.PLAYER_FOOD_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void firePlayerLevelChangeTest(int fromLevel, int toLevel, float fromProgress, float toProgress) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromLevel", fromLevel);
        attributes.put("toLevel", toLevel);
        attributes.put("deltaLevel", toLevel - fromLevel);
        attributes.put("fromProgress", fromProgress);
        attributes.put("toProgress", toProgress);
        attributes.put("deltaProgress", toProgress - fromProgress);
        emit(new AutomationEvent(AutomationEventType.PLAYER_LEVEL_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    public void firePlayerDeathTest(float health) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer player = client.player;
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("health", health);
        attributes.put("food", player == null ? 0 : player.getFoodData().getFoodLevel());
        attributes.put("dimension", currentDimensionId(client.level));
        attributes.put("x", player == null ? 0.0D : player.getX());
        attributes.put("y", player == null ? 0.0D : player.getY());
        attributes.put("z", player == null ? 0.0D : player.getZ());
        emit(new AutomationEvent(AutomationEventType.PLAYER_DEATH, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private long lastClockSecond = -1L;

    /** Posts one clock event per wall-clock second (catching up after a lag spike) while a schedule rule exists. */
    private void fireClockEvents(long nowMs) {
        long second = nowMs / 1000L;
        if (lastClockSecond < 0L || second - lastClockSecond > 5L) {
            lastClockSecond = second - 1L;
        }
        if (second == lastClockSecond) {
            return;
        }
        boolean wanted = capture != null || engine.hasEnabledRules(AutomationEventType.AT_TIME);
        for (long s = lastClockSecond + 1L; s <= second; s++) {
            if (wanted) {
                emit(new AutomationEvent(AutomationEventType.AT_TIME, s * 1000L, clientTickCounter, timeAttributes(s * 1000L, false)));
            }
        }
        lastClockSecond = second;
    }

    private record Delayed(int[] ticksLeft, Runnable task) {
    }

    private static final java.util.List<Delayed> DELAYED = new java.util.ArrayList<>();

    public static void runLaterTicks(int ticks, Runnable task) {
        synchronized (DELAYED) {
            DELAYED.add(new Delayed(new int[]{Math.max(1, ticks)}, task));
        }
    }

    private void runDelayed() {
        java.util.List<Runnable> due = null;
        synchronized (DELAYED) {
            if (DELAYED.isEmpty()) {
                return;
            }
            for (java.util.Iterator<Delayed> it = DELAYED.iterator(); it.hasNext(); ) {
                Delayed d = it.next();
                if (--d.ticksLeft()[0] <= 0) {
                    if (due == null) {
                        due = new java.util.ArrayList<>();
                    }
                    due.add(d.task());
                    it.remove();
                }
            }
        }
        if (due != null) {
            for (Runnable task : due) {
                try {
                    task.run();
                } catch (RuntimeException ignored) {
                    // a failing delayed action must not break the tick
                }
            }
        }
    }

    private void registerCommands(CommandDispatcher<ClientCommandSource> dispatcher, net.minecraft.commands.CommandBuildContext registryAccess) {
        AutomationCommands.register(dispatcher, this);
        me.m0dii.modules.variables.VariableCommands.register(dispatcher);
    }

    private void onClientTick(Minecraft client) {
        clientTickCounter++;
        long nowMs = System.currentTimeMillis();
        runDelayed();
        fireClockEvents(nowMs);
        if (capture != null || engine.hasEnabledRules(AutomationEventType.TICK_INTERVAL)) {
            emit(new AutomationEvent(AutomationEventType.TICK_INTERVAL, nowMs, clientTickCounter, buildTickAttributes(client)));
        }
        detectScreenChange(client, nowMs);
        pollers.tick(client, clientTickCounter);
        me.m0dii.modules.variables.UserVariables.tick();

        LocalPlayer player = client.player;
        ClientLevel world = client.level;
        if (player == null || world == null) {
            if (wasWorldLoaded) {
                postWorldLeaveEvent();
            }
            resetPlayerTracking();
            return;
        }

        String currentDimension = currentDimensionId(world);
        if (!wasWorldLoaded) {
            Map<String, Object> attributes = new LinkedHashMap<>();
            attributes.put("dimension", currentDimension);
            attributes.put("playerName", player.getName().getString());
            emit(new AutomationEvent(AutomationEventType.WORLD_JOIN, nowMs, clientTickCounter, attributes));
        } else if (lastDimensionId != null && !lastDimensionId.equals(currentDimension)) {
            Map<String, Object> attributes = new LinkedHashMap<>();
            attributes.put("fromDimension", lastDimensionId);
            attributes.put("toDimension", currentDimension);
            emit(new AutomationEvent(AutomationEventType.DIMENSION_CHANGE, nowMs, clientTickCounter, attributes));
        }

        Vec3 currentPos = currentPosition(player);
        if (lastPlayerPos != null && currentPos.distanceToSqr(lastPlayerPos) > 0.000001D) {
            postPlayerMoveEvent(lastPlayerPos, currentPos);
        }

        int currentHotbarSlot = player.getInventory().getSelectedSlot();
        if (lastHotbarSlot >= 0 && currentHotbarSlot != lastHotbarSlot) {
            postHotbarSlotChangedEvent(lastHotbarSlot, currentHotbarSlot);
        }

        ItemStack mainHand = player.getMainHandItem();
        String currentItemId = itemId(mainHand);
        String currentItemName = itemName(mainHand);
        if (lastHeldItemId != null && (!lastHeldItemId.equals(currentItemId) || !Objects.equals(lastHeldItemName, currentItemName))) {
            postHeldItemChangedEvent(lastHeldItemId, currentItemId, safe(lastHeldItemName), currentItemName);
        }

        float currentHealth = player.getHealth();
        if (!Float.isNaN(lastHealth) && Math.abs(currentHealth - lastHealth) > 0.0001F) {
            postPlayerHealthChangedEvent(lastHealth, currentHealth);
        }

        int currentFood = player.getFoodData().getFoodLevel();
        if (lastFood != Integer.MIN_VALUE && currentFood != lastFood) {
            postPlayerFoodChangedEvent(lastFood, currentFood);
        }

        int currentExperienceLevel = player.experienceLevel;
        float currentExperienceProgress = player.experienceProgress;
        if (lastExperienceLevel != Integer.MIN_VALUE
                && (currentExperienceLevel != lastExperienceLevel
                || Math.abs(currentExperienceProgress - lastExperienceProgress) > 0.0001F)) {
            postPlayerLevelChangedEvent(lastExperienceLevel, currentExperienceLevel, lastExperienceProgress, currentExperienceProgress);
        }

        boolean currentRaining = world.isRaining();
        boolean currentThundering = world.isThundering();
        if (lastRaining != null && lastThundering != null
                && (currentRaining != lastRaining || currentThundering != lastThundering)) {
            postWeatherChangedEvent(lastRaining, currentRaining, lastThundering, currentThundering);
        }

        boolean currentlyAlive = player.isAlive() && currentHealth > 0.0F;
        if (Boolean.TRUE.equals(lastAlive) && !currentlyAlive) {
            postPlayerDeathEvent(player, world);
        }

        wasWorldLoaded = true;
        lastDimensionId = currentDimension;
        lastPlayerPos = currentPos;
        lastPlayerName = player.getName().getString();
        lastHotbarSlot = currentHotbarSlot;
        lastHeldItemId = currentItemId;
        lastHeldItemName = currentItemName;
        lastHealth = currentHealth;
        lastFood = currentFood;
        lastExperienceLevel = currentExperienceLevel;
        lastExperienceProgress = currentExperienceProgress;
        lastRaining = currentRaining;
        lastThundering = currentThundering;
        lastAlive = currentlyAlive;
    }

    private void postPlayerMoveEvent(@NotNull Vec3 from, @NotNull Vec3 to) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromX", from.x);
        attributes.put("fromY", from.y);
        attributes.put("fromZ", from.z);
        attributes.put("toX", to.x);
        attributes.put("toY", to.y);
        attributes.put("toZ", to.z);
        attributes.put("deltaX", to.x - from.x);
        attributes.put("deltaY", to.y - from.y);
        attributes.put("deltaZ", to.z - from.z);
        attributes.put("distance", to.distanceTo(from));
        emit(new AutomationEvent(AutomationEventType.PLAYER_MOVE, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void detectScreenChange(@NotNull Minecraft client, long nowMs) {
        String currentScreen = currentScreenName(client.gui.screen());
        if (lastScreenName == null) {
            lastScreenName = currentScreen;
            return;
        }
        if (Objects.equals(lastScreenName, currentScreen)) {
            return;
        }
        emit(new AutomationEvent(
                AutomationEventType.SCREEN_CHANGED,
                nowMs,
                clientTickCounter,
                screenChangeAttributes(lastScreenName, currentScreen)
        ));
        lastScreenName = currentScreen;
    }

    private void postHotbarSlotChangedEvent(int fromSlot, int toSlot) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromSlot", fromSlot);
        attributes.put("toSlot", toSlot);
        emit(new AutomationEvent(AutomationEventType.HOTBAR_SLOT_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postHeldItemChangedEvent(@NotNull String fromItemId,
                                          @NotNull String toItemId,
                                          @NotNull String fromItemName,
                                          @NotNull String toItemName) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromItemId", fromItemId);
        attributes.put("toItemId", toItemId);
        attributes.put("fromItemName", fromItemName);
        attributes.put("toItemName", toItemName);
        emit(new AutomationEvent(AutomationEventType.HELD_ITEM_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postPlayerHealthChangedEvent(float fromHealth, float toHealth) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromHealth", fromHealth);
        attributes.put("toHealth", toHealth);
        attributes.put("deltaHealth", toHealth - fromHealth);
        emit(new AutomationEvent(AutomationEventType.PLAYER_HEALTH_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postPlayerFoodChangedEvent(int fromFood, int toFood) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromFood", fromFood);
        attributes.put("toFood", toFood);
        attributes.put("deltaFood", toFood - fromFood);
        emit(new AutomationEvent(AutomationEventType.PLAYER_FOOD_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postWorldLeaveEvent() {
        pollers.reset();
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromDimension", safe(lastDimensionId));
        attributes.put("playerName", safe(lastPlayerName));
        attributes.put("fromX", lastPlayerPos == null ? 0.0D : lastPlayerPos.x);
        attributes.put("fromY", lastPlayerPos == null ? 0.0D : lastPlayerPos.y);
        attributes.put("fromZ", lastPlayerPos == null ? 0.0D : lastPlayerPos.z);
        emit(new AutomationEvent(AutomationEventType.WORLD_LEAVE, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postWeatherChangedEvent(boolean fromRaining, boolean toRaining, boolean fromThundering, boolean toThundering) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromRaining", fromRaining);
        attributes.put("toRaining", toRaining);
        attributes.put("fromThundering", fromThundering);
        attributes.put("toThundering", toThundering);
        attributes.put("startedRaining", !fromRaining && toRaining);
        attributes.put("stoppedRaining", fromRaining && !toRaining);
        attributes.put("startedThundering", !fromThundering && toThundering);
        attributes.put("stoppedThundering", fromThundering && !toThundering);
        emit(new AutomationEvent(AutomationEventType.WEATHER_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postPlayerLevelChangedEvent(int fromLevel, int toLevel, float fromProgress, float toProgress) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromLevel", fromLevel);
        attributes.put("toLevel", toLevel);
        attributes.put("deltaLevel", toLevel - fromLevel);
        attributes.put("fromProgress", fromProgress);
        attributes.put("toProgress", toProgress);
        attributes.put("deltaProgress", toProgress - fromProgress);
        emit(new AutomationEvent(AutomationEventType.PLAYER_LEVEL_CHANGED, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private void postPlayerDeathEvent(@NotNull LocalPlayer player, @NotNull ClientLevel world) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("health", player.getHealth());
        attributes.put("food", player.getFoodData().getFoodLevel());
        attributes.put("dimension", currentDimensionId(world));
        attributes.put("x", player.getX());
        attributes.put("y", player.getY());
        attributes.put("z", player.getZ());
        emit(new AutomationEvent(AutomationEventType.PLAYER_DEATH, System.currentTimeMillis(), clientTickCounter, attributes));
    }

    private Map<String, Object> buildTickAttributes(Minecraft client) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("tick", clientTickCounter);
        attributes.put("worldLoaded", client.level != null);
        attributes.put("playerLoaded", client.player != null);
        attributes.put("screen", currentScreenName(client.gui.screen()));
        attributes.put("screenPresent", client.gui.screen() != null);
        if (client.level != null) {
            attributes.put("dimension", currentDimensionId(client.level));
            attributes.put("worldTime", client.level.getGameTime());
        }
        return attributes;
    }

    private void resetPlayerTracking() {
        wasWorldLoaded = false;
        lastDimensionId = null;
        lastPlayerPos = null;
        lastHotbarSlot = -1;
        lastHeldItemId = null;
        lastHeldItemName = null;
        lastPlayerName = null;
        lastHealth = Float.NaN;
        lastFood = Integer.MIN_VALUE;
        lastExperienceLevel = Integer.MIN_VALUE;
        lastExperienceProgress = Float.NaN;
        lastRaining = null;
        lastThundering = null;
        lastAlive = null;
    }

    private static Map<String, Object> screenChangeAttributes(@NotNull String fromScreen, @NotNull String toScreen) {
        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("fromScreen", fromScreen);
        attributes.put("toScreen", toScreen);
        attributes.put("fromScreenPresent", !fromScreen.isBlank());
        attributes.put("toScreenPresent", !toScreen.isBlank());
        return attributes;
    }

    private static String currentDimensionId(@Nullable ClientLevel world) {
        return world == null ? "" : world.dimension().identifier().toString();
    }

    private static Vec3 currentPosition(@NotNull LocalPlayer player) {
        return new Vec3(player.getX(), player.getY(), player.getZ());
    }

    private static String currentScreenName(@Nullable Screen screen) {
        if (screen == null) {
            return "";
        }
        String simpleName = screen.getClass().getSimpleName();
        return simpleName.isBlank() ? screen.getClass().getName() : simpleName;
    }

    private static String itemId(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return "";
        }
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static String itemName(@Nullable ItemStack stack) {
        return stack == null || stack.isEmpty() ? "" : stack.getHoverName().getString();
    }

    private static String displayNameFromItemId(@Nullable String itemId) {
        String raw = safe(itemId);
        if (raw.isBlank()) {
            return "";
        }
        int separator = raw.indexOf(':');
        String tail = separator >= 0 ? raw.substring(separator + 1) : raw;
        String[] parts = tail.split("_");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isBlank()) {
                continue;
            }
            if (!builder.isEmpty()) {
                builder.append(' ');
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return builder.toString();
    }

    private static String safe(@Nullable String value) {
        return value == null ? "" : value;
    }

    private static final class ClientContextSnapshotProvider implements AutomationEngine.ContextSnapshotProvider {
        @Override
        public @NotNull Map<String, Object> snapshot(@NotNull AutomationRule.ConditionSource source, @NotNull AutomationEvent event) {
            Minecraft client = Minecraft.getInstance();
            return switch (source) {
                case EVENT -> eventSnapshot(event);
                case CLIENT -> clientSnapshot(client);
                case PLAYER -> playerSnapshot(client.player, client.level);
                case WORLD -> worldSnapshot(client.level);
                case PLACEHOLDER -> Map.of();
            };
        }

        @Override
        public @Nullable Object resolve(@NotNull AutomationRule.ConditionSource source,
                                        @NotNull String field,
                                        @NotNull AutomationEvent event) {
            if (source == AutomationRule.ConditionSource.PLACEHOLDER) {
                Minecraft client = Minecraft.getInstance();
                if (client == null || client.player == null || field.isBlank()) {
                    return null;
                }
                return MacroPlaceholders.resolve(client, stripPlaceholderBraces(field));
            }
            return AutomationEngine.ContextSnapshotProvider.super.resolve(source, field, event);
        }

        private static Map<String, Object> eventSnapshot(AutomationEvent event) {
            Map<String, Object> values = new LinkedHashMap<>(event.attributes());
            values.put("type", event.type().name());
            values.put("eventType", event.type().name());
            values.put("timestampMs", event.timestampMs());
            values.put("clientTick", event.clientTick());
            return values;
        }

        private static Map<String, Object> clientSnapshot(Minecraft client) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("connected", client.player != null && client.level != null);
            values.put("screen", currentScreenName(client.gui.screen()));
            values.put("screenPresent", client.gui.screen() != null);
            values.put("paused", client.isPaused());
            values.put("worldLoaded", client.level != null);
            values.put("playerLoaded", client.player != null);
            return values;
        }

        private static Map<String, Object> playerSnapshot(@Nullable LocalPlayer player, @Nullable ClientLevel world) {
            Map<String, Object> values = new LinkedHashMap<>();
            if (player == null) {
                return values;
            }
            values.put("name", player.getName().getString());
            values.put("x", player.getX());
            values.put("y", player.getY());
            values.put("z", player.getZ());
            values.put("health", player.getHealth());
            values.put("maxHealth", player.getMaxHealth());
            values.put("food", player.getFoodData().getFoodLevel());
            values.put("sneaking", player.isShiftKeyDown());
            values.put("sprinting", player.isSprinting());
            values.put("dimension", currentDimensionId(world));
            values.put("hotbarSlot", player.getInventory().getSelectedSlot());
            values.put("mainHandItemId", itemId(player.getMainHandItem()));
            values.put("mainHandItemName", itemName(player.getMainHandItem()));
            values.put("experienceLevel", player.experienceLevel);
            values.put("experienceProgress", player.experienceProgress);
            values.put("alive", player.isAlive());
            if (world != null) {
                values.put("blockBelow", blockId(world, player.blockPosition().below()));
                values.put("blockAtFeet", blockId(world, player.blockPosition()));
                Minecraft mc = Minecraft.getInstance();
                if (mc.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                        && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                    values.put("lookingAtBlock", blockId(world, hit.getBlockPos()));
                }
            }
            return values;
        }

        private static String blockId(ClientLevel world, net.minecraft.core.BlockPos pos) {
            return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock()).toString();
        }

        private static Map<String, Object> worldSnapshot(@Nullable ClientLevel world) {
            Map<String, Object> values = new LinkedHashMap<>();
            if (world == null) {
                return values;
            }
            values.put("dimension", currentDimensionId(world));
            values.put("time", world.getGameTime());
            values.put("raining", world.isRaining());
            values.put("thundering", world.isThundering());
            return values;
        }

        private static String stripPlaceholderBraces(@NotNull String field) {
            String trimmed = field.trim();
            if (trimmed.startsWith("{") && trimmed.endsWith("}") && trimmed.length() > 2) {
                return trimmed.substring(1, trimmed.length() - 1).trim();
            }
            return trimmed;
        }
    }

    private static final class ClientBridge implements ActionExecutor.Bridge {
        @Override
        public boolean runMacro(@NotNull String macroId) {
            return CommandMacros.runMacroById(macroId);
        }

        @Override
        public ActionExecutor.ActionResult runScript(@NotNull String scriptFile, @NotNull Map<String, Object> context) {
            try {
                ScriptStorage.ensureAutomationExamples();
            } catch (Exception ignored) {
            }
            if (!ScriptStorage.exists(scriptFile)) {
                return ActionExecutor.ActionResult.error("Script '" + scriptFile + "' was not found in config/m0-dev-tools/scripts.");
            }
            String script;
            ScriptManager manager;
            try {
                script = ScriptStorage.readScript(scriptFile);
                manager = managerForScript(scriptFile);
            } catch (Exception e) {
                ModInfo.LOGGER.warn("Automation script '{}' could not be loaded: {}", scriptFile, e.getMessage());
                return ActionExecutor.ActionResult.error("Script '" + scriptFile + "' could not be loaded: " + e.getMessage());
            }

            if (ScriptDirectives.isAsync(script)) {
                ScriptRunner.run(scriptFile, manager, script, context, true, null);
                return ActionExecutor.ActionResult.ok("Script '" + scriptFile + "' started in the background.");
            }

            ScriptRunner.Outcome[] holder = new ScriptRunner.Outcome[1];
            ScriptRunner.run(scriptFile, manager, script, context, false, result -> holder[0] = result);
            ScriptRunner.Outcome outcome = holder[0];
            if (outcome != null && outcome.success()) {
                return ActionExecutor.ActionResult.ok("Script '" + scriptFile + "' result: " + outcome.displayText());
            }
            String error = outcome == null ? "no result" : outcome.error();
            return ActionExecutor.ActionResult.error("Script '" + scriptFile + "' failed: " + error);
        }

        @Override
        public boolean sendClientCommand(@NotNull String command) {
            Minecraft client = Minecraft.getInstance();
            if (client.player == null) {
                return false;
            }

            String raw = command.trim();
            if (raw.isEmpty()) {
                return false;
            }
            if (raw.startsWith("/")) {
                client.player.connection.sendCommand(raw.substring(1));
            } else {
                client.player.connection.sendChat(raw);
            }
            return true;
        }

        @Override
        public boolean showMessage(@NotNull String text, boolean actionbar, boolean ping) {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null) {
                return false;
            }
            if (actionbar) {
                player.sendOverlayMessage(Component.literal(text));
            } else {
                player.sendSystemMessage(Component.literal(text));
            }
            if (ping) {
                player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 0.6F, 1.4F);
            }
            return true;
        }

        @Override
        public boolean playSound(@NotNull String soundId, float volume, float pitch) {
            LocalPlayer player = Minecraft.getInstance().player;
            net.minecraft.resources.Identifier id = net.minecraft.resources.Identifier.tryParse(soundId.contains(":") ? soundId : "minecraft:" + soundId);
            if (player == null || id == null) {
                return false;
            }
            var sound = net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.getOptional(id);
            if (sound.isEmpty()) {
                return false;
            }
            player.playSound(sound.get(), Math.clamp(volume, 0.0F, 4.0F), Math.clamp(pitch, 0.5F, 2.0F));
            return true;
        }

        @Override
        public boolean showTitle(@NotNull String title, @NotNull String subtitle) {
            Minecraft client = Minecraft.getInstance();
            if (client.player == null) {
                return false;
            }
            client.gui.hud.setSubtitle(Component.literal(subtitle));
            client.gui.hud.setTitle(Component.literal(title));
            return true;
        }

        @Override
        public @Nullable String runRule(@NotNull String ruleId, @NotNull AutomationEvent event) {
            return INSTANCE.engine.runRuleNow(ruleId, event);
        }

        @Override
        public @Nullable String sendWebhook(@NotNull String url, @NotNull String text, @NotNull String username) {
            return Webhooks.send(url, text, username);
        }

        @Override
        public boolean appendLog(@NotNull String fileName, @NotNull String text) {
            return Webhooks.appendLog(fileName, text);
        }

        @Override
        public boolean runLater(int ticks, @NotNull Runnable task) {
            // The rest of a rule belongs to the world it started in.
            Object connection = Minecraft.getInstance().getConnection();
            runLaterTicks(ticks, () -> {
                if (Minecraft.getInstance().getConnection() == connection) {
                    task.run();
                }
            });
            return true;
        }

        @Override
        public boolean toggleModule(@NotNull String moduleId, @Nullable Boolean enabledState) {
            me.m0dii.modules.Module module = ModuleRegistry.findModuleById(moduleId);
            if (module == null) {
                return false;
            }
            if (enabledState == null) {
                module.toggleEnabled();
            } else {
                module.setEnabled(enabledState);
            }
            return true;
        }

        @Override
        public @Nullable Minecraft client() {
            return Minecraft.getInstance();
        }

        @Override
        public @Nullable LocalPlayer player() {
            return Minecraft.getInstance().player;
        }

        @Override
        public @Nullable ClientLevel world() {
            return Minecraft.getInstance().level;
        }

        private static ScriptManager managerForScript(String scriptFile) {
            return ScriptTypes.managerFor(scriptFile);
        }
    }
}
