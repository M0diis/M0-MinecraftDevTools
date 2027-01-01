package me.m0dii.modules.recorder;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.ModInfo;
import me.m0dii.mixin.KeyMappingAccessor;
import me.m0dii.modules.Module;
import me.m0dii.modules.baritone.BaritoneBridge;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.platform.Platform;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.utils.ConfigFileSafety;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.KeybindManager;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Records what the player does every tick (movement keys, looking, attack, use, hotbar slot) and plays it back, so a
 * routine such as walking a farm lane can be repeated. With Baritone installed it can first walk to the place the
 * recording started.
 */
public final class RecorderModule extends Module {
    public static final RecorderModule INSTANCE = new RecorderModule();

    public enum State {IDLE, RECORDING, TRAVELLING, REPLAYING}

    private static final Gson GSON = new Gson();
    private static final Path DIR = Platform.configDir().resolve("m0-dev-tools-recordings");
    /** Recordings longer than this stop on their own, 30 minutes. */
    private static final int MAX_FRAMES = 20 * 60 * 30;

    private State state = State.IDLE;
    private Recording recording;
    private Recording replaying;
    private int index;
    private int travelTicks;
    private boolean travelStarted;
    /** Final approach: walking the last blocks onto the exact recorded spot, with Baritone out of the way. */
    private boolean aligning;
    private boolean alignForward;
    private boolean alignSneak;
    private int alignTicks;
    /** Where the travel/align steps are heading, and the frame to resume from afterwards. */
    private double travelX, travelY, travelZ;
    private int resumeIndex;
    private int driftTicks;
    private int resyncs;
    private static final int MAX_RESYNCS = 6;
    private boolean attackHeld;
    private boolean useHeld;
    /** Container clicks and screen changes seen since the last recorded tick. */
    private final List<int[]> pendingEvents = new ArrayList<>();
    private boolean screenWasOpen;
    private int waitTicks;
    private String lastName;
    private final List<Recording> saved = new ArrayList<>();
    private boolean loaded;

    private RecorderModule() {
        super("recorder", "Action Recorder", true);
    }

    @Override
    public void register() {
        trackKeybind(KeybindManager.registerPressedKeybind(KeybindCatalog.RECORDER_RECORD.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.RECORDER_RECORD.defaultKey(), client -> {
                    if (isEnabled()) {
                        toggleRecording();
                    }
                }));
        trackKeybind(KeybindManager.registerPressedKeybind(KeybindCatalog.RECORDER_REPLAY.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.RECORDER_REPLAY.defaultKey(), client -> {
                    if (isEnabled()) {
                        toggleReplay();
                    }
                }));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    @Override
    protected void onDisable() {
        stop();
    }

    // ---- state ----------------------------------------------------------------------------------------------------

    public State state() {
        return state;
    }

    public int frameCount() {
        return state == State.RECORDING && recording != null ? recording.frames.size()
                : replaying != null ? replaying.frames.size() : 0;
    }

    /** A short line for the panel, the Click GUI and the {recorder.state} placeholder. */
    public String describe() {
        return switch (state) {
            case IDLE -> "Idle";
            case RECORDING -> String.format(Locale.ROOT, "Recording %s", clock(recording.frames.size()));
            case TRAVELLING -> aligning ? "Lining up with the start" : "Walking to the start (Baritone)";
            case REPLAYING -> String.format(Locale.ROOT, "Replaying %s %d%%", replaying.name,
                    replaying.frames.isEmpty() ? 0 : index * 100 / replaying.frames.size());
        };
    }

    public static String clock(int frames) {
        int seconds = frames / 20;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void say(String message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendOverlayMessage(Component.literal("Recorder: " + message));
        }
    }

    // ---- recording ------------------------------------------------------------------------------------------------

    public void toggleRecording() {
        if (state == State.RECORDING) {
            stopRecording();
        } else {
            startRecording();
        }
    }

    public void startRecording() {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return;
        }
        stop();
        recording = new Recording(LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")));
        recording.dimension = client.level.dimension().toString();
        recording.startX = client.player.getX();
        recording.startY = client.player.getY();
        recording.startZ = client.player.getZ();
        pendingEvents.clear();
        screenWasOpen = client.gui.screen() instanceof AbstractContainerScreen<?>;
        state = State.RECORDING;
        say("recording started");
    }

    public void stopRecording() {
        if (state != State.RECORDING) {
            return;
        }
        Recording done = recording;
        state = State.IDLE;
        recording = null;
        if (done == null || done.frames.isEmpty()) {
            say("nothing recorded");
            return;
        }
        save(done);
        lastName = done.name;
        loadAll();
        say("saved " + done.name + " (" + clock(done.frames.size()) + ")");
    }

    // ---- replaying ------------------------------------------------------------------------------------------------

    public void toggleReplay() {
        if (state == State.REPLAYING || state == State.TRAVELLING) {
            stop();
            return;
        }
        Recording last = lastName == null ? null : find(lastName);
        if (last == null && !all().isEmpty()) {
            last = all().getFirst();
        }
        if (last != null) {
            replay(last);
        } else {
            say("no recording yet");
        }
    }

    public void replay(Recording target) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || target == null || target.frames.isEmpty()) {
            return;
        }
        stop();
        lastName = target.name;
        replaying = target;
        double away = Math.sqrt(client.player.distanceToSqr(target.startX, target.startY, target.startZ));
        boolean sameDimension = target.dimension.isEmpty() || target.dimension.equals(client.level.dimension().toString());
        if (ModConfig.recorderTravelToStart && !sameDimension) {
            say("this was recorded in another dimension");
            replaying = null;
            return;
        }
        resyncs = 0;
        resumeIndex = 0;
        driftTicks = 0;
        if (ModConfig.recorderTravelToStart && away > 2 && BaritoneBridge.available()) {
            if (!travelTo(target.startX, target.startY, target.startZ, 0)) {
                say("Baritone refused to walk to the start");
                replaying = null;
                return;
            }
            say("walking to the start, then replaying");
            return;
        }
        if (ModConfig.recorderTravelToStart && away > 0.15 && away <= 8) {
            // Close enough to walk the rest by hand, onto the exact spot.
            travelX = target.startX;
            travelY = target.startY;
            travelZ = target.startZ;
            resumeIndex = 0;
            startAligning();
            return;
        }
        if (away > 3) {
            say(String.format(Locale.ROOT, "you are %.0f blocks from where this was recorded", away));
        }
        beginReplay();
    }

    /** Sends Baritone to a spot; once there the recorder lines up exactly and resumes the replay at the given frame. */
    private boolean travelTo(double x, double y, double z, int resumeAt) {
        BaritoneBridge.allowDrops();
        if (!BaritoneBridge.run(String.format(Locale.ROOT, "goto %d %d %d", (int) Math.floor(x), (int) Math.floor(y),
                (int) Math.floor(z)))) {
            return false;
        }
        travelX = x;
        travelY = y;
        travelZ = z;
        resumeIndex = resumeAt;
        travelTicks = 0;
        travelStarted = false;
        aligning = false;
        state = State.TRAVELLING;
        return true;
    }

    /**
     * The player has strayed from the recorded path, for example by falling off at a slightly different spot. Back up to
     * the last moment the player stood still (so there is no momentum to match), walk back there and carry on from it.
     */
    private void resync(Minecraft client, int at) {
        releaseKeys();
        if (++resyncs > MAX_RESYNCS) {
            say("lost the recorded path too many times, stopped");
            stop();
            return;
        }
        int from = Math.max(0, at - 400);
        int resume = at;
        for (int i = at; i > from; i--) {
            Recording.Frame a = replaying.frames.get(i);
            Recording.Frame b = replaying.frames.get(i - 1);
            if (a.hasPosition() && b.hasPosition() && Math.abs(a.x() - b.x()) < 0.005 && Math.abs(a.y() - b.y()) < 0.005
                    && Math.abs(a.z() - b.z()) < 0.005 && !hasEvent(a, Recording.EV_CLICK)) {
                resume = i;
                break;
            }
        }
        Recording.Frame target = replaying.frames.get(resume);
        driftTicks = 0;
        double away = Math.sqrt(client.player.distanceToSqr(target.x(), target.y(), target.z()));
        if (BaritoneBridge.available() && away > 2) {
            if (travelTo(target.x(), target.y(), target.z(), resume)) {
                say("off the recorded path, walking back to it");
                return;
            }
        }
        if (away <= 8) {
            travelX = target.x();
            travelY = target.y();
            travelZ = target.z();
            resumeIndex = resume;
            say("off the recorded path, lining up again");
            startAligning();
            return;
        }
        say(String.format(Locale.ROOT, "lost the recorded path (%.0f blocks away), stopped", away));
        stop();
    }

    /** Baritone stops somewhere in the goal's block; this walks onto the exact recorded position and facing. */
    private void startAligning() {
        BaritoneBridge.cancel();
        aligning = true;
        alignForward = false;
        alignSneak = false;
        alignTicks = 0;
        state = State.TRAVELLING;
    }

    private void alignStep(Minecraft client) {
        var player = client.player;
        double dx = travelX - player.getX();
        double dz = travelZ - player.getZ();
        double dist = Math.sqrt(dx * dx + dz * dz);
        var motion = player.getDeltaMovement();
        double speed = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        if (dist <= 0.12 && speed < 0.02 && player.onGround()) {
            finishAligning();
            return;
        }
        if (++alignTicks > 200) {
            say("could not line up exactly with the start");
            finishAligning();
            return;
        }
        // Always face the spot and walk at it, slowly for the last stretch so the player does not overshoot.
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(0);
        alignForward = dist > 0.1 + speed * 2.0;
        alignSneak = dist < 1.2;
    }

    private void finishAligning() {
        aligning = false;
        alignForward = false;
        alignSneak = false;
        beginReplay();
    }

    private void beginReplay() {
        index = Math.max(0, Math.min(resumeIndex, replaying.frames.size() - 1));
        resumeIndex = 0;
        driftTicks = 0;
        applyFrame(replaying.frames.get(index));
        state = State.REPLAYING;
    }

    public void stop() {
        if (state == State.RECORDING) {
            stopRecording();
            return;
        }
        if (state == State.TRAVELLING) {
            BaritoneBridge.cancel();
        }
        if (state == State.REPLAYING || state == State.TRAVELLING) {
            releaseKeys();
            say("stopped");
        }
        state = State.IDLE;
        replaying = null;
        aligning = false;
        alignForward = false;
        alignSneak = false;
    }

    /** The input the player's keys give this tick, replaced by the recorded one while a replay runs. Called by a mixin. */
    public Input overrideInput(Input real) {
        if (state == State.TRAVELLING && aligning) {
            return new Input(alignForward, false, false, false, false, alignSneak, false);
        }
        if (state != State.REPLAYING || replaying == null || index >= replaying.frames.size()) {
            return real;
        }
        Recording.Frame frame = replaying.frames.get(index);
        return new Input(frame.has(Recording.FORWARD), frame.has(Recording.BACK), frame.has(Recording.LEFT),
                frame.has(Recording.RIGHT), frame.has(Recording.JUMP), frame.has(Recording.SNEAK),
                frame.has(Recording.SPRINT));
    }

    private void tick(Minecraft client) {
        if (state == State.IDLE) {
            return;
        }
        if (client.player == null || client.level == null) {
            // Saves a recording in progress; lets go of the keys and Baritone when replaying.
            stop();
            return;
        }
        switch (state) {
            case RECORDING -> record(client);
            case TRAVELLING -> {
                if (aligning) {
                    alignStep(client);
                    break;
                }
                travelTicks++;
                boolean busy = BaritoneBridge.busy();
                travelStarted |= busy;
                double away = Math.sqrt(client.player.distanceToSqr(travelX, travelY, travelZ));
                if (travelStarted && !busy || !travelStarted && travelTicks > 20 * 15) {
                    // Baritone is done (it stops inside the goal block) or never began, for example with no path.
                    if (away <= 4) {
                        startAligning();
                    } else {
                        say(String.format(Locale.ROOT, "Baritone could not reach the start (%.0f blocks away)", away));
                        state = State.IDLE;
                        replaying = null;
                    }
                }
            }
            case REPLAYING -> {
                Recording.Frame frame = replaying.frames.get(index);
                boolean container = client.gui.screen() instanceof AbstractContainerScreen<?>;
                if (client.gui.screen() != null && !container || container && !frame.has(Recording.SCREEN)
                        && !hasEvent(frame, Recording.EV_CLOSE)) {
                    // Opening a menu the recording did not have hands control back, so a replay can be interrupted.
                    stop();
                    return;
                }
                if (frame.hasPosition() && !container && index > 0) {
                    var p = client.player;
                    double h = Math.hypot(p.getX() - frame.x(), p.getZ() - frame.z());
                    if (h > 0.75 || Math.abs(p.getY() - frame.y()) > 1.0) {
                        if (++driftTicks >= 3) {
                            resync(client, index);
                            return;
                        }
                    } else {
                        driftTicks = 0;
                    }
                }
                if (needsContainer(frame) && !container) {
                    // The server has not opened the chest yet; hold the replay a moment rather than lose the clicks.
                    if (++waitTicks <= 60) {
                        return;
                    }
                }
                waitTicks = 0;
                applyFrame(frame);
                index++;
                if (index >= replaying.frames.size()) {
                    releaseKeys();
                    if (ModConfig.recorderLoop) {
                        index = 0;
                        resyncs = 0;
                    } else {
                        say("replay finished");
                        state = State.IDLE;
                        replaying = null;
                    }
                }
            }
            default -> {
            }
        }
    }

    /** Called by a mixin for every click the player makes in a container or the inventory. */
    public void onContainerClick(int slot, int button, ContainerInput type) {
        if (state == State.RECORDING) {
            pendingEvents.add(new int[]{Recording.EV_CLICK, slot, button, type.ordinal()});
        }
    }

    private void record(Minecraft client) {
        if (recording.frames.size() >= MAX_FRAMES) {
            say("recording limit reached");
            stopRecording();
            return;
        }
        int flags = 0;
        boolean screenOpen = client.gui.screen() instanceof AbstractContainerScreen<?>;
        if (screenOpen && !screenWasOpen && client.gui.screen() instanceof InventoryScreen) {
            pendingEvents.add(new int[]{Recording.EV_OPEN_INVENTORY});
        } else if (!screenOpen && screenWasOpen) {
            pendingEvents.add(new int[]{Recording.EV_CLOSE});
        }
        screenWasOpen = screenOpen;
        flags |= screenOpen ? Recording.SCREEN : 0;
        if (client.gui.screen() == null || screenOpen) {
            Input keys = client.player.input.keyPresses;
            flags |= keys.forward() ? Recording.FORWARD : 0;
            flags |= keys.backward() ? Recording.BACK : 0;
            flags |= keys.left() ? Recording.LEFT : 0;
            flags |= keys.right() ? Recording.RIGHT : 0;
            flags |= keys.jump() ? Recording.JUMP : 0;
            flags |= keys.shift() ? Recording.SNEAK : 0;
            flags |= keys.sprint() || client.player.isSprinting() ? Recording.SPRINT : 0;
            flags |= client.options.keyAttack.isDown() ? Recording.ATTACK : 0;
            flags |= client.options.keyUse.isDown() ? Recording.USE : 0;
        }
        recording.frames.add(new Recording.Frame(flags, client.player.getYRot(), client.player.getXRot(),
                client.player.getInventory().getSelectedSlot(), pendingEvents.isEmpty() ? List.of()
                : new ArrayList<>(pendingEvents), client.player.getX(), client.player.getY(), client.player.getZ()));
        pendingEvents.clear();
    }

    /** Looking, attack, use and hotbar slot for the next tick; the movement keys come through {@link #overrideInput}. */
    private void applyFrame(Recording.Frame frame) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        client.player.setYRot(frame.yaw());
        client.player.setXRot(frame.pitch());
        client.player.setYHeadRot(frame.yaw());
        if (client.player.getInventory().getSelectedSlot() != frame.slot()) {
            client.player.getInventory().setSelectedSlot(frame.slot());
        }
        applyEvents(client, frame);
        attackHeld = press(client.options.keyAttack, frame.has(Recording.ATTACK), attackHeld);
        useHeld = press(client.options.keyUse, frame.has(Recording.USE), useHeld);
    }

    private static boolean hasEvent(Recording.Frame frame, int kind) {
        for (int[] event : frame.events()) {
            if (event[0] == kind) {
                return true;
            }
        }
        return false;
    }

    /** Whether this tick clicks in a container that has to be open first. */
    private static boolean needsContainer(Recording.Frame frame) {
        return hasEvent(frame, Recording.EV_CLICK);
    }

    private void applyEvents(Minecraft client, Recording.Frame frame) {
        for (int[] event : frame.events()) {
            switch (event[0]) {
                case Recording.EV_CLICK -> {
                    if (client.gameMode != null && client.gui.screen() instanceof AbstractContainerScreen<?>
                            && event.length >= 4 && event[3] >= 0 && event[3] < ContainerInput.values().length
                            && event[1] < client.player.containerMenu.slots.size()) {
                        client.gameMode.handleContainerInput(client.player.containerMenu.containerId, event[1], event[2],
                                ContainerInput.values()[event[3]], client.player);
                    }
                }
                case Recording.EV_OPEN_INVENTORY -> {
                    if (client.gui.screen() == null) {
                        client.gui.setScreen(new InventoryScreen(client.player));
                    }
                }
                case Recording.EV_CLOSE -> {
                    if (client.gui.screen() instanceof AbstractContainerScreen<?>) {
                        client.player.closeContainer();
                    }
                }
                default -> {
                }
            }
        }
    }

    private static boolean press(KeyMapping mapping, boolean down, boolean wasDown) {
        mapping.setDown(down);
        if (down && !wasDown) {
            KeyMapping.click(((KeyMappingAccessor) mapping).m0dev$getKey());
        }
        return down;
    }

    private void releaseKeys() {
        Minecraft client = Minecraft.getInstance();
        if (attackHeld) {
            client.options.keyAttack.setDown(false);
        }
        if (useHeld) {
            client.options.keyUse.setDown(false);
        }
        attackHeld = false;
        useHeld = false;
    }

    // ---- files ----------------------------------------------------------------------------------------------------

    private static void save(Recording recording) {
        try {
            Files.createDirectories(DIR);
            ConfigFileSafety.writeAtomically(DIR.resolve(recording.name + ".json"), GSON.toJson(recording.toJson()));
        } catch (IOException e) {
            ModInfo.LOGGER.error("Failed to save recording {}: {}", recording.name, e.getMessage());
        }
    }

    /** Saved recordings, newest first. */
    public List<Recording> all() {
        if (!loaded) {
            loadAll();
        }
        return saved;
    }

    public void loadAll() {
        loaded = true;
        saved.clear();
        if (!Files.isDirectory(DIR)) {
            return;
        }
        try (Stream<Path> files = Files.list(DIR)) {
            files.filter(path -> path.getFileName().toString().endsWith(".json")).forEach(path -> {
                try {
                    saved.add(Recording.fromJson(GSON.fromJson(Files.readString(path), JsonObject.class)));
                } catch (Exception e) {
                    ModInfo.LOGGER.warn("Skipping unreadable recording {}: {}", path.getFileName(), e.getMessage());
                }
            });
        } catch (IOException e) {
            ModInfo.LOGGER.error("Failed to list recordings: {}", e.getMessage());
        }
        saved.sort((a, b) -> b.name.compareTo(a.name));
    }

    public Recording find(String name) {
        for (Recording recording : all()) {
            if (recording.name.equals(name)) {
                return recording;
            }
        }
        return null;
    }

    public void delete(String name) {
        try {
            Files.deleteIfExists(DIR.resolve(name + ".json"));
        } catch (IOException e) {
            ModInfo.LOGGER.error("Failed to delete recording {}: {}", name, e.getMessage());
        }
        loadAll();
    }

    // ---- Click GUI ------------------------------------------------------------------------------------------------

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + (isEnabled() ? "ON" : "OFF"));
        settings.add(state == State.RECORDING ? "Stop recording" : "Start recording");
        settings.add(state == State.REPLAYING || state == State.TRAVELLING ? "Stop replay" : "Replay last");
        settings.add("Loop: " + (ModConfig.recorderLoop ? "ON" : "OFF"));
        settings.add("Walk to start first (Baritone): " + (ModConfig.recorderTravelToStart ? "ON" : "OFF"));
        settings.add("Open panel");
        settings.add("Status: " + describe());
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1 -> toggleRecording();
            case 2 -> toggleReplay();
            case 3 -> ModConfig.updateAndSave(() -> ModConfig.recorderLoop = !ModConfig.recorderLoop);
            case 4 -> ModConfig.updateAndSave(() -> ModConfig.recorderTravelToStart = !ModConfig.recorderTravelToStart);
            case 5 -> openPanel();
            default -> {
            }
        }
    }

    public static void openPanel() {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(MacroWorkbenchScreen.create(client.gui.screen(), MacroWorkbenchScreen.Tab.AUTOPILOT));
    }
}
