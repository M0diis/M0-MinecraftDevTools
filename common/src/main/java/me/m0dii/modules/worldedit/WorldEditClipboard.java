package me.m0dii.modules.worldedit;

import me.m0dii.M0DevTools;
import me.m0dii.modules.schematics.Schematic;
import me.m0dii.modules.schematics.SchematicSession;
import me.m0dii.platform.event.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * What {@code //copy} holds: blocks and where they were relative to the player. {@code //paste} puts them at the same
 * offset from where the player stands then. Client thread only.
 */
public final class WorldEditClipboard {
    /** The blocks and the position of their minimum corner relative to the player's block. */
    public record Content(Schematic schematic, BlockPos offset) {
    }

    private static @Nullable Content content;
    private static boolean preview;
    private static int revision;
    private static boolean transformed;

    private WorldEditClipboard() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level == null) {
                clear();
            }
        });
    }

    public static @Nullable Content content() {
        return content;
    }

    /** Whether the ghost of the clipboard should be drawn. */
    public static boolean previewShown() {
        return preview && content != null && WorldEditModule.INSTANCE.isEnabled();
    }

    /** Raised by every change, for the renderer. */
    public static int revision() {
        return revision;
    }

    static void copy(Consumer<String> report) {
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
        if (selection.volume() > WorldEditLimits.MAX_VOLUME) {
            report.accept("The selection is too big to copy (max " + WorldEditLimits.MAX_VOLUME + " blocks).");
            return;
        }
        BlockPos offset = selection.min().subtract(client.player.blockPosition());
        MinecraftServer server = client.getSingleplayerServer();
        ResourceKey<Level> dimension = client.level.dimension();
        if (server == null) {
            report.accept(store(client.level, selection, offset)
                    + " Container contents are not available from a multiplayer server.");
            return;
        }
        // The integrated server knows the contents of containers.
        server.execute(() -> {
            ServerLevel level = server.getLevel(dimension);
            Schematic schematic;
            try {
                schematic = level == null ? null : capture(level, selection);
            } catch (RuntimeException e) {
                client.execute(() -> report.accept("Could not copy: " + e.getMessage()));
                return;
            }
            client.execute(() -> {
                if (schematic != null && client.level != null) {
                    set(new Content(schematic, offset));
                    report.accept(copied(schematic));
                }
            });
        });
    }

    private static String store(Level level, WorldEditSelection selection, BlockPos offset) {
        try {
            Schematic schematic = capture(level, selection);
            set(new Content(schematic, offset));
            return copied(schematic);
        } catch (RuntimeException e) {
            M0DevTools.LOGGER.warn("Could not copy the selection", e);
            return "Could not copy: " + e.getMessage();
        }
    }

    private static Schematic capture(Level level, WorldEditSelection selection) {
        return Schematic.capture(level, selection.min(), selection.max(), "clipboard", "");
    }

    private static String copied(Schematic schematic) {
        return "Copied " + schematic.volume() + " blocks. //paste places them relative to you; //rotate and //flip turn them.";
    }

    /** True once after //rotate or //flip changed the clipboard, so the gizmo keeps its place. */
    static boolean consumeTransformed() {
        boolean was = transformed;
        transformed = false;
        return was;
    }

    static String rotate(int degrees) {
        if (content == null) {
            return "The clipboard is empty. Use //copy first.";
        }
        if (degrees % 90 != 0) {
            return "Rotate by a multiple of 90 degrees.";
        }
        Rotation rotation = Rotation.values()[Math.floorMod(degrees / 90, 4)];
        Schematic schematic = content.schematic();
        set(new Content(schematic.transformed(Mirror.NONE, rotation),
                ClipboardMath.rotate(content.offset(), schematic.sizeX(), schematic.sizeZ(), rotation)));
        transformed = true;
        return "Rotated the clipboard by " + Math.floorMod(degrees, 360) + " degrees.";
    }

    static String flip(Direction direction) {
        if (content == null) {
            return "The clipboard is empty. Use //copy first.";
        }
        Schematic schematic = content.schematic();
        if (direction.getAxis() == Direction.Axis.Y) {
            set(new Content(schematic.flippedVertically(),
                    ClipboardMath.flipVertically(content.offset(), schematic.sizeY())));
        } else {
            Mirror mirror = direction.getAxis() == Direction.Axis.X ? Mirror.FRONT_BACK : Mirror.LEFT_RIGHT;
            set(new Content(schematic.transformed(mirror, Rotation.NONE),
                    ClipboardMath.mirror(content.offset(), schematic.sizeX(), schematic.sizeZ(), mirror)));
        }
        transformed = true;
        return "Flipped the clipboard " + direction.getName() + ".";
    }

    static String paste(boolean skipAir) {
        Minecraft client = Minecraft.getInstance();
        if (content != null && WorldEditGizmo.active()) {
            // The gizmo marks where the ghost is: paste exactly there.
            return pasteAt(WorldEditGizmo.minCorner().subtract(content.offset()), skipAir);
        }
        return client.player == null ? pasteAt(null, skipAir) : pasteAt(client.player.blockPosition(), skipAir);
    }

    /** Pastes with the clipboard origin at {@code origin} (a brush click, for example). */
    static String pasteAt(BlockPos origin, boolean skipAir) {
        Minecraft client = Minecraft.getInstance();
        if (content == null) {
            return "The clipboard is empty. Use //copy first.";
        }
        if (client.player == null) {
            return "Join a world first.";
        }
        String error = SchematicSession.send(content.schematic(),
                origin.offset(content.offset()), !skipAir);
        if (error != null) {
            return error;
        }
        preview = false;
        revision++;
        return "Sent the clipboard to be pasted. //undo reverts it.";
    }

    /** Shows the ghost of the clipboard, as the gizmo needs. */
    static void showPreview() {
        preview = true;
        revision++;
    }

    /** Asks the renderer to look again, after the gizmo moved the paste origin. */
    static void touch() {
        revision++;
    }

    static String togglePreview() {
        if (content == null) {
            return "The clipboard is empty. Use //copy first.";
        }
        preview = !preview;
        revision++;
        return preview ? "Showing where //paste would put the clipboard." : "Preview hidden.";
    }

    public static String clear() {
        if (content == null) {
            return "The clipboard is empty.";
        }
        content = null;
        preview = false;
        revision++;
        return "Clipboard cleared.";
    }

    static void set(Content changed) {
        transformed = false;
        content = changed;
        preview = true;
        revision++;
    }
}
