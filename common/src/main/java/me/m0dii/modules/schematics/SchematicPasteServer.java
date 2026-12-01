package me.m0dii.modules.schematics;

import me.m0dii.utils.ModText;
import me.m0dii.M0DevTools;
import me.m0dii.modules.worldedit.WorldEditSyncServer;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.network.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Collects the parts of a pasted schematic. Only operators get anything stored. */
public final class SchematicPasteServer {
    private static final class Upload {
        final ByteArrayOutputStream data = new ByteArrayOutputStream();
        final int count;
        int next;

        Upload(int count) {
            this.count = count;
        }
    }

    /** Server thread only. At most one upload per player, replaced by the next one. */
    private static final Map<UUID, Upload> UPLOADS = new HashMap<>();
    private static boolean registered;

    private SchematicPasteServer() {
    }

    public static void registerReceivers() {
        if (registered) {
            return;
        }
        registered = true;
        ServerPlayNetworking.registerGlobalReceiver(SchematicPayloads.PastePartPayload.ID, (payload, context) ->
                context.server().execute(() -> receive(context.player(), payload)));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> UPLOADS.clear());
    }

    private static void receive(ServerPlayer player, SchematicPayloads.PastePartPayload part) {
        if (player == null) {
            return;
        }
        if (!Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player.createCommandSourceStack())) {
            if (part.index() == 0) {
                player.sendSystemMessage(ModText.line("WE", "You need permission level 2 to paste schematics."));
            }
            return;
        }
        if (part.index() == 0 && part.count() > 0 && part.count() <= SchematicPayloads.MAX_PARTS) {
            UPLOADS.put(player.getUUID(), new Upload(part.count()));
        }
        Upload upload = UPLOADS.get(player.getUUID());
        if (upload == null || part.index() != upload.next || part.count() != upload.count) {
            UPLOADS.remove(player.getUUID());
            return;
        }
        upload.data.writeBytes(part.data());
        if (++upload.next < upload.count) {
            return;
        }
        UPLOADS.remove(player.getUUID());
        try {
            Schematic schematic = LitematicCodec
                    .fromBytes(upload.data.toByteArray(), WorldEditSyncServer.MAX_PASTE_VOLUME)
                    .schematic();
            WorldEditSyncServer.paste(player, schematic, part.origin(), part.includeAir());
        } catch (IOException | RuntimeException e) {
            M0DevTools.LOGGER.warn("Could not paste a schematic from {}", player.getName().getString(), e);
            player.sendSystemMessage(ModText.line("WE", "Could not paste: " + e.getMessage()));
        }
    }
}
