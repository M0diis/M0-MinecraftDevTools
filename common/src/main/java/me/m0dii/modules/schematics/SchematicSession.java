package me.m0dii.modules.schematics;

import me.m0dii.M0DevTools;
import me.m0dii.modules.worldedit.WorldEditSelection;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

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
            String size = schematic.sizeX() + "x" + schematic.sizeY() + "x" + schematic.sizeZ();
            return "Loaded " + name + " (" + size + ") in front of you."
                    + (result.unknownBlocks().isEmpty() ? "" : " Unknown blocks became air: "
                    + String.join(", ", result.unknownBlocks()));
        } catch (IOException | RuntimeException e) {
            M0DevTools.LOGGER.warn("Could not load schematic {}", name, e);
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
            M0DevTools.LOGGER.warn("Could not save schematic {}", name, e);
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
            placement = null;
            layer = -1;
            revision++;
        }
    }

    private static void change(Placement changed) {
        placement = changed;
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
        String error = send(placement.schematic(), placement.origin(), includeAir);
        return error != null ? error : "Sent " + placement.file() + " to be pasted. //undo reverts it.";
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
            M0DevTools.LOGGER.warn("Could not send blocks to paste", e);
            return "Could not paste: " + e.getMessage();
        }
    }

    /** What the placement is made of, most missing first. Blocks in unloaded chunks count as not placed. */
    public static List<Material> materials() {
        Minecraft client = Minecraft.getInstance();
        if (placement == null || client.player == null || client.level == null) {
            return List.of();
        }
        Schematic schematic = placement.schematic();
        boolean here = placement.dimension().equals(client.level.dimension());
        Map<Item, long[]> counts = new HashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int y = 0; y < schematic.sizeY(); y++) {
            for (int z = 0; z < schematic.sizeZ(); z++) {
                for (int x = 0; x < schematic.sizeX(); x++) {
                    BlockState state = schematic.get(x, y, z);
                    int amount = state == null ? 0 : itemCount(state);
                    if (amount == 0) {
                        continue;
                    }
                    Item item = state.getBlock().asItem();
                    if (item == Items.AIR) {
                        continue;
                    }
                    long[] count = counts.computeIfAbsent(item, ignored -> new long[2]);
                    count[0] += amount;
                    pos.set(placement.origin().getX() + x, placement.origin().getY() + y, placement.origin().getZ() + z);
                    if (here && client.level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)
                            && client.level.getBlockState(pos).getBlock() == state.getBlock()) {
                        count[1] += amount;
                    }
                }
            }
        }
        Inventory inventory = client.player.getInventory();
        Map<Item, Long> held = new HashMap<>();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.isEmpty()) {
                held.merge(stack.getItem(), (long) stack.getCount(), Long::sum);
            }
        }
        return counts.entrySet().stream()
                .map(entry -> new Material(entry.getKey(), entry.getValue()[0], entry.getValue()[1],
                        held.getOrDefault(entry.getKey(), 0L)))
                .sorted(Comparator.comparingLong(Material::missing).thenComparingLong(Material::required).reversed())
                .toList();
    }

    /** How many items a block takes: none for the second half of two-block blocks, two for double slabs. */
    static int itemCount(BlockState state) {
        if (state.isAir()) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return 0;
        }
        if (state.hasProperty(BlockStateProperties.BED_PART)
                && state.getValue(BlockStateProperties.BED_PART) == BedPart.HEAD) {
            return 0;
        }
        return state.hasProperty(BlockStateProperties.SLAB_TYPE)
                && state.getValue(BlockStateProperties.SLAB_TYPE) == SlabType.DOUBLE ? 2 : 1;
    }
}
