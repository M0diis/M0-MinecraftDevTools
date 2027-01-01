package me.m0dii.modules.schematics;

import me.m0dii.utils.ConfigFileSafety;
import me.m0dii.ModInfo;
import me.m0dii.modules.schematics.edit.EditHistory;
import me.m0dii.modules.schematics.edit.SchematicEdits;
import me.m0dii.modules.schematics.materials.MaterialEdits;
import me.m0dii.modules.schematics.materials.MaterialList;
import me.m0dii.modules.schematics.materials.RawMaterials;
import me.m0dii.modules.schematics.materials.RecipeIndexes;
import me.m0dii.modules.schematics.verify.BlockEquivalence;
import me.m0dii.modules.schematics.verify.SchematicVerifier;
import me.m0dii.modules.worldedit.WorldEditSelection;
import me.m0dii.modules.worldedit.WorldEditSyncPayloads;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;

/**
 * The one schematic placed in the world and everything that can be done with it, shared by the commands and the
 * workbench tab. Client thread only. Every action reports its outcome as a message.
 */
public final class SchematicSession {
    /** Largest selection that can be saved; capturing happens within one tick. */
    private static final long MAX_SAVE_VOLUME = 4L * 1024 * 1024;
    private static final double CROSSHAIR_REACH = 128;

    /** An item needed to build the placement. {@code placed} counts those already in the right spot. */
    public record Material(Item item, long required, long placed, long inInventory) {
        public long missing() {
            return Math.max(0, required - placed - inInventory);
        }
    }

    public record Placement(String file, Schematic source, Schematic schematic, BlockPos origin, Mirror mirror,
                            Rotation rotation, ResourceKey<Level> dimension) {
        public BlockPos max() {
            return origin.offset(schematic.sizeX() - 1, schematic.sizeY() - 1, schematic.sizeZ() - 1);
        }
    }

    /** Blocks one nudge moves, in the order the step setting cycles through them. */
    private static final int[] STEPS = {1, 5, 16};
    /** Empty blocks left between the player and a placement put in front of them. */
    private static final int FRONT_GAP = 2;

    /** A direction as the player sees it. */
    public enum Nudge {
        FORWARD, BACK, LEFT, RIGHT, UP, DOWN;

        Direction from(Direction facing) {
            return switch (this) {
                case FORWARD -> facing;
                case BACK -> facing.getOpposite();
                case LEFT -> facing.getCounterClockWise();
                case RIGHT -> facing.getClockWise();
                case UP -> Direction.UP;
                case DOWN -> Direction.DOWN;
            };
        }
    }

    /** The placement and shown layer at one moment, so that adjustments can be taken back. */
    public record Snapshot(@Nullable Placement placement, int layer) {
    }

    private static int step = STEPS[0];
    private static @Nullable Placement placement;
    /** The only height shown, counted from the bottom of the schematic; -1 shows everything. */
    private static int layer = -1;
    private static int revision;

    private SchematicSession() {
    }

    public static @Nullable Placement placement() {
        return placement;
    }

    public static int layer() {
        return layer;
    }

    /** Raised by every change, for the renderer. */
    static int revision() {
        return revision;
    }

    public static String load(String name) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null) {
            return "Join a world first.";
        }
        try {
            LitematicCodec.Result result = SchematicFiles.load(name);
            Schematic schematic = result.schematic();
            BlockPos origin = frontOrigin(client.player.blockPosition(), facing(), schematic.sizeX(),
                    schematic.sizeZ());
            change(new Placement(name, schematic, schematic, origin, Mirror.NONE, Rotation.NONE,
                    client.level.dimension()));
            layer = -1;
            HISTORY.clear();
            invalidateVerify();
            loadMaterialEdits(name);
            String size = schematic.sizeX() + "x" + schematic.sizeY() + "x" + schematic.sizeZ();
            return "Loaded " + name + " (" + size + ") in front of you."
                    + (result.unknownBlocks().isEmpty() ? "" : " Unknown blocks became air: "
                    + String.join(", ", result.unknownBlocks()));
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not load schematic {}", name, e);
            return "Could not load " + name + ": " + e.getMessage();
        }
    }

    /**
     * Saves the WorldEdit selection. In singleplayer the blocks are read from the integrated server, which includes
     * container contents; the result then arrives a moment later.
     */
    public static void saveSelection(String name, boolean overwrite, Consumer<String> report) {
        Minecraft client = Minecraft.getInstance();
        WorldEditSelection selection = WorldEditSelection.fromDebugDrawSelection();
        if (client.player == null || client.level == null) {
            report.accept("Join a world first.");
            return;
        }
        if (selection == null) {
            report.accept("No selection. Set //pos1 and //pos2 first.");
            return;
        }
        if (selection.volume() > MAX_SAVE_VOLUME) {
            report.accept("The selection is too big to save (max " + MAX_SAVE_VOLUME + " blocks).");
            return;
        }
        if (SchematicFiles.resolve(SchematicFiles.folder(), name) == null) {
            report.accept("Not a usable file name: " + name);
            return;
        }
        String author = client.player.getName().getString();
        MinecraftServer server = client.getSingleplayerServer();
        ResourceKey<Level> dimension = client.level.dimension();
        if (server == null) {
            report.accept(captureAndSave(client.level, selection, name, author, overwrite)
                    + " Container contents are not available from a multiplayer server.");
            return;
        }
        server.execute(() -> {
            ServerLevel level = server.getLevel(dimension);
            String message = level == null ? "That dimension is not available."
                    : captureAndSave(level, selection, name, author, overwrite);
            client.execute(() -> report.accept(message));
        });
    }

    private static String captureAndSave(Level level, WorldEditSelection selection, String name, String author,
                                         boolean overwrite) {
        try {
            Schematic schematic = Schematic.capture(level, selection.min(), selection.max(), name, author);
            SchematicFiles.save(name, schematic, overwrite);
            return "Saved " + name + " (" + schematic.countNonAir() + " blocks).";
        } catch (FileAlreadyExistsException e) {
            return name + " already exists.";
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not save schematic {}", name, e);
            return "Could not save " + name + ": " + e.getMessage();
        }
    }

    public static String moveToPlayer() {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.player == null || client.level == null) {
            return "Load a schematic first.";
        }
        change(new Placement(placement.file(), placement.source(), placement.schematic(), client.player.blockPosition(),
                placement.mirror(), placement.rotation(), client.level.dimension()));
        return "Moved to " + placement.origin().toShortString() + ".";
    }

    /** Puts the whole placement just ahead of the player, at foot height. */
    public static String moveInFront() {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.player == null || client.level == null) {
            return "Load a schematic first.";
        }
        return moveTo(frontOrigin(client.player.blockPosition(), facing(), placement.schematic().sizeX(),
                placement.schematic().sizeZ()), client.level.dimension());
    }

    /** Stands the placement on the block the player looks at, centred on it. */
    public static String moveToCrosshair() {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.player == null || client.level == null) {
            return "Load a schematic first.";
        }
        Entity viewer = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        if (!(viewer.pick(CROSSHAIR_REACH, 1.0f, false) instanceof BlockHitResult hit)
                || hit.getType() == HitResult.Type.MISS) {
            return "Look at a block first.";
        }
        BlockPos at = hit.getBlockPos().relative(hit.getDirection());
        return moveTo(at.offset(-placement.schematic().sizeX() / 2, 0, -placement.schematic().sizeZ() / 2),
                client.level.dimension());
    }

    private static String moveTo(BlockPos origin, ResourceKey<Level> dimension) {
        change(new Placement(placement.file(), placement.source(), placement.schematic(), origin,
                placement.mirror(), placement.rotation(), dimension));
        return "Moved to " + origin.toShortString() + ".";
    }

    /** Where the minimum corner goes for a box of this size to start ahead of the player and be centred on them. */
    static BlockPos frontOrigin(BlockPos player, Direction facing, int sizeX, int sizeZ) {
        int ahead = FRONT_GAP + 1;
        return switch (facing) {
            case NORTH -> player.offset(-sizeX / 2, 0, 1 - ahead - sizeZ);
            case SOUTH -> player.offset(-sizeX / 2, 0, ahead);
            case WEST -> player.offset(1 - ahead - sizeX, 0, -sizeZ / 2);
            case EAST -> player.offset(ahead, 0, -sizeZ / 2);
            default -> player;
        };
    }

    /** Moves one step in a direction relative to where the player is facing. */
    public static String nudge(Nudge nudge) {
        return move(nudge.from(facing()), step);
    }

    /** The horizontal direction the player looks in; in freecam, the camera's. */
    public static Direction facing() {
        Minecraft client = Minecraft.getInstance();
        Entity viewer = client.getCameraEntity() != null ? client.getCameraEntity() : client.player;
        return viewer == null ? Direction.NORTH : viewer.getDirection();
    }

    public static int step() {
        return step;
    }

    public static String cycleStep() {
        int next = 0;
        for (int i = 0; i < STEPS.length; i++) {
            if (STEPS[i] == step) {
                next = (i + 1) % STEPS.length;
            }
        }
        step = STEPS[next];
        return "Nudges move " + step + (step == 1 ? " block." : " blocks.");
    }

    public static Snapshot snapshot() {
        return new Snapshot(placement, layer);
    }

    public static String restore(Snapshot snapshot) {
        placement = snapshot.placement();
        invalidateVerify();
        layer = snapshot.layer();
        revision++;
        return "Changes taken back.";
    }

    public static String move(Direction direction, int distance) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        change(new Placement(placement.file(), placement.source(), placement.schematic(),
                placement.origin().relative(direction, distance), placement.mirror(), placement.rotation(),
                placement.dimension()));
        return "Moved to " + placement.origin().toShortString() + ".";
    }

    /** Rotates a quarter turn clockwise around the horizontal centre. */
    public static String rotate() {
        return rotate(Rotation.CLOCKWISE_90);
    }

    public static String rotate(Rotation turn) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        return transform(placement.mirror(), placement.rotation().getRotated(turn));
    }

    /** Cycles through no mirroring, left to right and front to back. */
    public static String mirror() {
        if (placement == null) {
            return "Load a schematic first.";
        }
        Mirror[] values = Mirror.values();
        return transform(values[(placement.mirror().ordinal() + 1) % values.length], placement.rotation());
    }

    private static String transform(Mirror mirror, Rotation rotation) {
        Placement current = placement;
        Schematic turned = current.source().transformed(mirror, rotation);
        BlockPos origin = centredOrigin(current.origin(), current.schematic().sizeX(), current.schematic().sizeZ(),
                turned.sizeX(), turned.sizeZ());
        change(new Placement(current.file(), current.source(), turned, origin, mirror, rotation, current.dimension()));
        return "Rotation " + degrees(rotation) + ", mirror " + mirror.name().toLowerCase(java.util.Locale.ROOT) + ".";
    }

    /**
     * Keeps a box in place when its width and length swap. The division rounds toward zero, so that turning back
     * returns exactly to where it was.
     */
    static BlockPos centredOrigin(BlockPos origin, int oldX, int oldZ, int newX, int newZ) {
        return origin.offset((oldX - newX) / 2, 0, (oldZ - newZ) / 2);
    }

    public static int degrees(Rotation rotation) {
        return rotation.ordinal() * 90;
    }

    /** Shows one height at a time; stepping below the first or above the last shows everything again. */
    public static String stepLayer(int step) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        int count = placement.schematic().sizeY() + 1;
        return setLayer(Math.floorMod(layer + 1 + step, count) - 1);
    }

    public static String setLayer(int value) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        layer = Math.clamp(value, -1, placement.schematic().sizeY() - 1);
        revision++;
        return layer < 0 ? "Showing all layers." : "Showing layer " + (layer + 1) + " of " + placement.schematic().sizeY() + ".";
    }

    public static String unload() {
        if (placement == null) {
            return "No schematic is loaded.";
        }
        clear();
        return "Schematic removed.";
    }

    static void clear() {
        if (placement != null) {
            HISTORY.clear();
            invalidateVerify();
            verifyLive = false;
            placement = null;
            layer = -1;
            revision++;
        }
    }

    private static void change(Placement changed) {
        placement = changed;
        invalidateVerify();
        layer = Math.min(layer, changed.schematic().sizeY() - 1);
        revision++;
    }

    /** Sends the placement to the server, which builds it as one undoable WorldEdit edit. */
    public static String paste(boolean includeAir) {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.level == null) {
            return "Load a schematic first.";
        }
        if (!placement.dimension().equals(client.level.dimension())) {
            return "The schematic is placed in another dimension.";
        }
        // With one layer shown, only that layer is pasted: what you see is what is built.
        if (layer >= 0) {
            return pasteLayers(layer + 1, layer + 1, includeAir);
        }
        String error = send(placement.schematic(), placement.origin(), includeAir);
        if (error != null) {
            return error;
        }
        HISTORY.push(new EditHistory.Entry<>("paste of " + placement.file(), true, snapshot(), snapshot()));
        return "Sent " + placement.file() + " to be pasted. //litematic undo (or //undo) reverts it.";
    }

    /** Sends blocks to be pasted with their minimum corner at {@code origin}; returns why it failed, if it did. */
    public static @Nullable String send(Schematic schematic, BlockPos origin, boolean includeAir) {
        if (!ClientPlayNetworking.canSend(SchematicPayloads.PastePartPayload.ID)) {
            return "Pasting needs the mod on the server.";
        }
        try {
            byte[] data = LitematicCodec.toBytes(schematic);
            List<byte[]> parts = new ArrayList<>();
            for (int at = 0; at < data.length; at += SchematicPayloads.PART_BYTES) {
                parts.add(Arrays.copyOfRange(data, at, Math.min(data.length, at + SchematicPayloads.PART_BYTES)));
            }
            if (parts.size() > SchematicPayloads.MAX_PARTS) {
                return "Too large to send to the server.";
            }
            for (int i = 0; i < parts.size(); i++) {
                ClientPlayNetworking.send(new SchematicPayloads.PastePartPayload(i, parts.size(), origin,
                        includeAir, parts.get(i)));
            }
            return null;
        } catch (IOException | RuntimeException e) {
            ModInfo.LOGGER.warn("Could not send blocks to paste", e);
            return "Could not paste: " + e.getMessage();
        }
    }

    // ---- materials ----

    /** How many items a block takes: none for the second half of two-block blocks, two for double slabs. */
    static int itemCount(BlockState state) {
        return MaterialList.blockItemCount(state);
    }

    private static MaterialEdits materialEdits = new MaterialEdits();
    private static List<MaterialList.Line> countedLines = List.of();
    private static @Nullable Schematic countedFor;

    /** What the placement needs, counted (blocks, container contents, entities) and then edited by the player. */
    public static List<MaterialList.Line> requiredLines() {
        if (placement == null) {
            return List.of();
        }
        if (countedFor != placement.schematic()) {
            countedLines = MaterialList.count(placement.schematic());
            countedFor = placement.schematic();
        }
        return materialEdits.apply(countedLines);
    }

    public static MaterialEdits materialEdits() {
        return materialEdits;
    }

    /** What the placement is made of, most missing first. Blocks in unloaded chunks count as not placed. */
    public static List<Material> materials() {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.player == null || client.level == null) {
            return List.of();
        }
        requestVerify();
        Map<String, Long> placed = verifyReport == null ? Map.of() : verifyReport.placedItems();
        Map<String, Long> held = heldItems(client);
        List<Material> result = new ArrayList<>();
        for (MaterialList.Line line : requiredLines()) {
            Item item = itemById(line.item());
            if (item != null) {
                // Only blocks can be placed in the world; what a container or frame should hold is simply needed.
                result.add(new Material(item, line.total(), Math.min(line.blocks(), placed.getOrDefault(line.item(), 0L)),
                        held.getOrDefault(line.item(), 0L)));
            }
        }
        result.sort(Comparator.comparingLong(Material::missing).thenComparingLong(Material::required).reversed());
        return result;
    }

    /**
     * What has to be gathered, as raw materials: the items still missing, or everything the build needs, broken
     * down through their crafting recipes. {@code inInventory} is how much of the raw item the player holds.
     */
    /**
     * What one kind of item breaks down into through crafting recipes (planks into logs, and so on), most first.
     * Empty when the item is itself a raw material or the recipes are not known.
     */
    public static List<Material> breakDown(Item item, long amount) {
        Minecraft client = Minecraft.getInstance();
        if (amount <= 0 || client.player == null || !canBreakDown()) {
            return List.of();
        }
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        RawMaterials.Result raw = RawMaterials.expand(Map.of(id, amount), recipes());
        if (raw.raw().size() == 1 && raw.raw().containsKey(id)) {
            return List.of();
        }
        Map<String, Long> held = heldItems(client);
        List<Material> parts = new ArrayList<>();
        raw.raw().forEach((rawId, count) -> {
            Item part = itemById(rawId);
            if (part != null) {
                parts.add(new Material(part, count, 0, held.getOrDefault(rawId, 0L)));
            }
        });
        parts.sort(Comparator.comparingLong(Material::required).reversed());
        return parts;
    }

    public static List<Material> rawMaterials(boolean missingOnly) {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.player == null || client.level == null) {
            return List.of();
        }
        Map<String, Long> need = new HashMap<>();
        for (Material material : materials()) {
            long amount = missingOnly ? material.missing() : material.required();
            if (amount > 0) {
                need.put(BuiltInRegistries.ITEM.getKey(material.item()).toString(), amount);
            }
        }
        RawMaterials.Result raw = RawMaterials.expand(need, recipes());
        Map<String, Long> held = heldItems(client);
        List<Material> result = new ArrayList<>();
        raw.raw().forEach((id, amount) -> {
            Item item = itemById(id);
            if (item != null) {
                result.add(new Material(item, amount, 0, held.getOrDefault(id, 0L)));
            }
        });
        result.sort(Comparator.comparingLong(Material::missing).thenComparingLong(Material::required).reversed());
        return result;
    }

    private static Map<String, Long> heldItems(Minecraft client) {
        Inventory inventory = client.player.getInventory();
        Map<String, Long> held = new HashMap<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                held.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), (long) stack.getCount(),
                        Long::sum);
            }
        }
        return held;
    }

    private static @Nullable Item itemById(String id) {
        Identifier identifier = Identifier.tryParse(id);
        return identifier == null ? null : BuiltInRegistries.ITEM.getOptional(identifier).orElse(null);
    }

    private static @Nullable RawMaterials.RecipeIndex recipeIndex;
    private static @Nullable MinecraftServer recipeServer;

    /** The recipes of the integrated server; without one (multiplayer) nothing can be broken down. */
    private static RawMaterials.RecipeIndex recipes() {
        MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
        if (server == null) {
            return RecipeIndexes.empty();
        }
        if (recipeIndex == null || recipeServer != server) {
            recipeIndex = RecipeIndexes.fromRecipes(server.getRecipeManager().getRecipes());
            recipeServer = server;
        }
        return recipeIndex;
    }

    /** Whether raw material breakdown can work here: only an integrated server knows the recipes. */
    public static boolean canBreakDown() {
        return Minecraft.getInstance().getSingleplayerServer() != null;
    }

    private static void loadMaterialEdits(String name) {
        materialEdits = new MaterialEdits();
        Path file = SchematicFiles.sidecar(SchematicFiles.folder(), name, ".materials.json");
        if (file != null && Files.isRegularFile(file)) {
            try {
                materialEdits = MaterialEdits.fromJson(Files.readString(file));
            } catch (IOException e) {
                ModInfo.LOGGER.warn("Could not read {}", file, e);
            }
        }
    }

    /** Saves the material edits next to the schematic, or deletes the file when there are none. */
    private static String saveMaterialEdits() {
        if (placement == null) {
            return "Load a schematic first.";
        }
        Path file = SchematicFiles.sidecar(SchematicFiles.folder(), placement.file(), ".materials.json");
        if (file == null) {
            return "Not a usable file name.";
        }
        try {
            if (materialEdits.isEmpty()) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(file.getParent());
                ConfigFileSafety.writeAtomically(file, materialEdits.toJson());
            }
            return "";
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not save {}", file, e);
            return "Could not save the material edits: " + e.getMessage();
        }
    }

    /** Fixes how many of an item the build needs. */
    public static String setMaterialAmount(String item, long amount) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        materialEdits.setAmount(item, amount);
        String saved = saveMaterialEdits();
        return saved.isEmpty() ? item + " set to " + amount + "." : saved;
    }

    public static String ignoreMaterial(String item, boolean ignore) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        materialEdits.setIgnored(item, ignore);
        String saved = saveMaterialEdits();
        return saved.isEmpty() ? item + (ignore ? " is left out." : " is counted again.") : saved;
    }

    /** Takes back the edits of one item, or of all when {@code item} is null. */
    public static String resetMaterials(@Nullable String item) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        if (item == null) {
            materialEdits.clear();
        } else {
            materialEdits.reset(item);
        }
        String saved = saveMaterialEdits();
        return saved.isEmpty() ? "Material list restored." : saved;
    }

    // ---- verification ----

    /** Cells compared per client tick: a few milliseconds' worth, so that big builds are checked without a stall. */
    private static final long VERIFY_CELLS_PER_TICK = 40_000;
    private static final int VERIFY_ERRORS = 5_000;
    private static final int VERIFY_RESCAN_TICKS = 60;

    private static SchematicVerifier.@Nullable Run verifyRun;
    private static SchematicVerifier.@Nullable Report verifyReport;
    private static boolean verifyLive;
    private static int verifyIdleTicks;
    private static @Nullable BlockEquivalence equivalence;

    /** The rules for blocks that count as the same, loaded from the schematics folder on first use. */
    public static BlockEquivalence equivalence() {
        if (equivalence == null) {
            equivalence = new BlockEquivalence();
            Path file = SchematicFiles.equivalenceFile();
            if (Files.isRegularFile(file)) {
                try {
                    List<String> problems = new ArrayList<>();
                    equivalence = BlockEquivalence.parse(Files.readAllLines(file), problems);
                    problems.forEach(problem -> ModInfo.LOGGER.warn("equivalence.txt: {}", problem));
                } catch (IOException e) {
                    ModInfo.LOGGER.warn("Could not read {}", file, e);
                }
            }
        }
        return equivalence;
    }

    /** Changes the rules through the callback, then saves them and compares again. Returns an error, or "". */
    public static String changeEquivalence(Consumer<BlockEquivalence> change) {
        BlockEquivalence rules = equivalence();
        try {
            change.accept(rules);
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
        Path file = SchematicFiles.equivalenceFile();
        try {
            if (rules.isEmpty()) {
                Files.deleteIfExists(file);
            } else {
                Files.createDirectories(file.getParent());
                ConfigFileSafety.writeAtomically(file, String.join("\n", rules.toLines()) + "\n");
            }
        } catch (IOException e) {
            ModInfo.LOGGER.warn("Could not save {}", file, e);
            return "Changed, but could not save: " + e.getMessage();
        }
        invalidateVerify();
        revision++;
        return "";
    }

    public static SchematicVerifier.@Nullable Report verification() {
        return verifyReport;
    }

    /** How far the running comparison is (0 to 1), or -1 when none is running. */
    public static double verifyProgress() {
        return verifyRun == null || verifyRun.isDone() ? -1 : verifyRun.fraction();
    }

    public static boolean verifyLive() {
        return verifyLive;
    }

    public static String setVerifyLive(boolean live) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        verifyLive = live;
        if (live) {
            startVerify();
        }
        return live ? "Checking the build continuously." : "Stopped checking continuously.";
    }

    /** Starts comparing the placement with the world, from the beginning. */
    public static String startVerify() {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.level == null) {
            return "Load a schematic first.";
        }
        if (!placement.dimension().equals(client.level.dimension())) {
            return "The schematic is placed in another dimension.";
        }
        Placement current = placement;
        ClientLevel level = client.level;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        verifyRun = new SchematicVerifier.Run(current.schematic(), (x, y, z) -> {
            pos.set(current.origin().getX() + x, current.origin().getY() + y, current.origin().getZ() + z);
            if (level.isOutsideBuildHeight(pos) || !level.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
                return null;
            }
            return level.getBlockState(pos);
        }, equivalence(), VERIFY_ERRORS);
        verifyIdleTicks = 0;
        return "Checking " + current.file() + ".";
    }

    /** Starts a comparison only if there is no result and none running (used by whatever shows the results). */
    static void requestVerify() {
        if (verifyRun == null && verifyReport == null) {
            startVerify();
        }
    }

    private static void invalidateVerify() {
        verifyRun = null;
        verifyReport = null;
    }

    /** Called every client tick: advances the comparison and, while checking live, starts the next one. */
    static void tickVerify(Minecraft client) {
        if (placement == null || client.level == null) {
            invalidateVerify();
            return;
        }
        if (verifyRun != null) {
            verifyRun.step(VERIFY_CELLS_PER_TICK);
            // A report copies the error list and sorts the block lines, so a running check only shows one now and then.
            if (verifyRun.isDone() || verifyReport == null || client.level.getGameTime() % 10 == 0) {
                verifyReport = verifyRun.report();
            }
            if (verifyRun.isDone()) {
                verifyRun = null;
                verifyIdleTicks = 0;
            }
        } else if (verifyLive && ++verifyIdleTicks >= VERIFY_RESCAN_TICKS) {
            startVerify();
        }
    }

    // ---- editing ----

    private static final EditHistory<Snapshot> HISTORY = new EditHistory<>(50);

    public static EditHistory<Snapshot> history() {
        return HISTORY;
    }

    /** Applies a change to the placement as one undoable step. */
    private static String edit(String label, UnaryOperator<Placement> change, String message) {
        Snapshot before = snapshot();
        placement = change.apply(placement);
        layer = Math.min(layer, placement.schematic().sizeY() - 1);
        revision++;
        invalidateVerify();
        HISTORY.push(new EditHistory.Entry<>(label, false, before, snapshot()));
        return message;
    }

    /** The placement with a different source schematic, shown in the same mirror and rotation. */
    private static Placement withSource(Placement current, Schematic source) {
        Schematic shown = source.transformed(current.mirror(), current.rotation());
        return new Placement(current.file(), source, shown, current.origin(), current.mirror(), current.rotation(),
                current.dimension());
    }

    /** Replaces every state of one block with the same state of another ("swap oak stairs for spruce stairs"). */
    public static String swapBlock(Block from, Block to) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        SchematicEdits.Outcome outcome = SchematicEdits.swapBlock(placement.source(), from, to);
        if (outcome.changed() == 0) {
            return BlockEquivalence.name(from) + " is not in the schematic.";
        }
        String label = "swap " + BlockEquivalence.name(from) + " for " + BlockEquivalence.name(to);
        return edit(label, current -> withSource(current, outcome.schematic()),
                "Swapped " + outcome.changed() + " " + BlockEquivalence.name(from) + " for "
                        + BlockEquivalence.name(to) + ".");
    }

    /** Turns the placement on its side: quarter turns around the X or Z axis. */
    public static String tilt(Direction.Axis axis, int quarterTurns) {
        if (placement == null) {
            return "Load a schematic first.";
        }
        if (axis == Direction.Axis.Y) {
            return "Use rotate for turns around the vertical axis.";
        }
        if (Math.floorMod(quarterTurns, 4) == 0) {
            return "That is no turn at all.";
        }
        Placement current = placement;
        Schematic turned = current.schematic().rotatedAround(axis, quarterTurns);
        BlockPos origin = centredOrigin(current.origin(), current.schematic().sizeX(), current.schematic().sizeZ(),
                turned.sizeX(), turned.sizeZ());
        // The turn is baked in: from here on the turned schematic is the source, with no yaw or mirror on top.
        return edit("tilt " + axis.getName(), unused -> new Placement(current.file(), turned, turned, origin,
                        Mirror.NONE, Rotation.NONE, current.dimension()),
                "Turned " + Math.floorMod(quarterTurns, 4) * 90 + "° around " + axis.getName().toUpperCase(Locale.ROOT)
                        + ". Blocks that cannot face up or down (stairs, doors) keep their state.");
    }

    /** Takes the latest edit or paste back; a paste is undone on the server, as a WorldEdit //undo. */
    public static String undo() {
        EditHistory.Entry<Snapshot> entry = HISTORY.peekUndo();
        if (entry == null) {
            return "Nothing to undo.";
        }
        if (entry.paste()) {
            String error = sendServerHistory(WorldEditSyncPayloads.Operation.UNDO);
            if (error != null) {
                return error;
            }
        } else {
            restore(entry.before());
            invalidateVerify();
        }
        HISTORY.undo();
        return "Undid " + entry.label() + (entry.paste() ? " (your latest WorldEdit edit was reverted)." : ".");
    }

    public static String redo() {
        EditHistory.Entry<Snapshot> entry = HISTORY.peekRedo();
        if (entry == null) {
            return "Nothing to redo.";
        }
        if (entry.paste()) {
            String error = sendServerHistory(WorldEditSyncPayloads.Operation.REDO);
            if (error != null) {
                return error;
            }
        } else {
            restore(entry.after());
            invalidateVerify();
        }
        HISTORY.redo();
        return "Redid " + entry.label() + ".";
    }

    private static @Nullable String sendServerHistory(WorldEditSyncPayloads.Operation operation) {
        if (!ClientPlayNetworking.canSend(WorldEditSyncPayloads.EditRequestPayload.ID)) {
            return "Undoing a paste needs the mod on the server.";
        }
        ClientPlayNetworking.send(new WorldEditSyncPayloads.EditRequestPayload(operation, BlockPos.ZERO, BlockPos.ZERO,
                "BOX", "", "", 0, "", false));
        return null;
    }

    /** Pastes only layers {@code from} to {@code to}, counted from 1 at the bottom. */
    public static String pasteLayers(int from, int to, boolean includeAir) {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.level == null) {
            return "Load a schematic first.";
        }
        if (!placement.dimension().equals(client.level.dimension())) {
            return "The schematic is placed in another dimension.";
        }
        int low = Math.clamp(Math.min(from, to), 1, placement.schematic().sizeY());
        int high = Math.clamp(Math.max(from, to), 1, placement.schematic().sizeY());
        Schematic part = SchematicEdits.layers(placement.schematic(), low, high);
        String error = send(part, placement.origin().offset(0, low - 1, 0), includeAir);
        if (error != null) {
            return error;
        }
        String what = low == high ? "layer " + low : "layers " + low + " to " + high;
        HISTORY.push(new EditHistory.Entry<>("paste of " + what, true, snapshot(), snapshot()));
        return "Sent " + what + " of " + placement.file() + " to be pasted. //litematic undo reverts it.";
    }
}
