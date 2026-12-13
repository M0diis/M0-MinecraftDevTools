package me.m0dii.modules.datapack;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.resources.Identifier;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import me.m0dii.modules.selectorxray.SelectorXrayModule;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The parts of the editor that only ever concern the local game client: its resource packs, textures and crosshair. */
final class ClientAssets {
    private ClientAssets() {
    }

    static CompletableFuture<Void> xrayOff() {
        return Minecraft.getInstance().submit(() -> SelectorXrayModule.INSTANCE.stop());
    }

    static CompletableFuture<String> resourcePackState(String folderName) {
        Minecraft mc = Minecraft.getInstance();
        return mc.submit(() -> {
            var repository = mc.getResourcePackRepository();
            repository.reload();
            String id = "file/" + folderName;
            if (!repository.getAvailableIds().contains(id)) {
                return "unlisted";
            }
            return repository.getSelectedIds().contains(id) ? "on" : "off";
        });
    }

    static CompletableFuture<String> enableResourcePack(String folderName) {
        Minecraft mc = Minecraft.getInstance();
        CompletableFuture<String> result = new CompletableFuture<>();
        mc.execute(() -> {
            var repository = mc.getResourcePackRepository();
            repository.reload();
            String id = "file/" + folderName;
            if (!repository.getAvailableIds().contains(id)) {
                result.complete("The game does not list " + folderName + " as a resource pack. Check that it has a pack.mcmeta.");
                return;
            }
            String message;
            if (repository.getSelectedIds().contains(id)) {
                mc.reloadResourcePacks();
                message = "Reloaded resources; " + folderName + " was already on.";
            } else {
                List<String> selected = new ArrayList<>(repository.getSelectedIds());
                selected.add(id);
                repository.setSelected(selected);
                // Reloads by itself when the selection changed.
                mc.options.updateResourcePacks(repository);
                message = "Turned on " + folderName + " and reloaded resources.";
            }
            // The reload runs behind a loading overlay; report back once that is gone.
            String done = message;
            Thread waiter = new Thread(() -> {
                try {
                    Thread.sleep(300);
                    for (int i = 0; i < 600; i++) {
                        boolean loading = mc.submit(() -> mc.gui.overlay() != null).get();
                        if (!loading) {
                            break;
                        }
                        Thread.sleep(100);
                    }
                    result.complete(done);
                } catch (Exception e) {
                    result.complete(done);
                }
            }, "m0-resource-reload");
            waiter.setDaemon(true);
            waiter.start();
        });
        return result;
    }

    static Path resourcePacksDir() {
        return Minecraft.getInstance().getResourcePackDirectory().toAbsolutePath().normalize();
    }

    static int[] resourcePackFormat() {
        var format = SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES);
        return new int[]{format.major(), format.minor()};
    }

    static CompletableFuture<List<String>> assetIds(String folder, String extension) {
        return Minecraft.getInstance().submit(() -> Minecraft.getInstance().getResourceManager()
                .listResources(folder, id -> id.getPath().endsWith(extension)).keySet().stream()
                .map(id -> id.getNamespace() + ":" + id.getPath().substring(folder.length() + 1,
                        id.getPath().length() - extension.length()))
                .sorted().toList());
    }

    static CompletableFuture<byte[]> assetBytes(String folder, String id, String extension) {
        return Minecraft.getInstance().submit(() -> {
            Identifier parsed = Identifier.tryParse(id);
            if (parsed == null) {
                throw new IllegalArgumentException("Not an id: " + id);
            }
            var resource = Minecraft.getInstance().getResourceManager()
                    .getResource(Identifier.fromNamespaceAndPath(parsed.getNamespace(), folder + "/" + parsed.getPath() + extension));
            if (resource.isEmpty()) {
                throw new IllegalStateException(id + " has no file in " + folder + ".");
            }
            try (var in = resource.get().open()) {
                return in.readAllBytes();
            } catch (java.io.IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    static byte[] icon(String id) {
        Identifier parsed = Identifier.tryParse(id);
        if (parsed == null) {
            return null;
        }
        var manager = Minecraft.getInstance().getResourceManager();
        String path = parsed.getPath();
        // Stairs, slabs, buttons and the like have no texture of their own; they borrow their material's.
        String base = path.replaceFirst("_(stairs|slab|fence_gate|fence|button|pressure_plate|wall|sign|hanging_sign|door|trapdoor)$", "");
        List<String> candidates = new ArrayList<>(List.of("item/" + path, "block/" + path, "item/" + path + "_spawn_egg",
                "block/" + path + "_front", "block/" + path + "_side", "block/" + path + "_top"));
        if (!base.equals(path)) {
            candidates.addAll(List.of("block/" + base + "_planks", "block/" + base, "block/" + base + "s", "block/" + base + "_block",
                    "block/" + base + "_top"));
        }
        for (String candidate : candidates) {
            var resource = manager.getResource(Identifier.fromNamespaceAndPath(parsed.getNamespace(), "textures/" + candidate + ".png"));
            if (resource.isPresent()) {
                try (var in = resource.get().open()) {
                    return in.readAllBytes();
                } catch (java.io.IOException e) {
                    return null;
                }
            }
        }
        return null;
    }

    static CompletableFuture<List<String>> crosshair() {
        Minecraft client = Minecraft.getInstance();
        return client.submit(() -> {
            List<String> options = new ArrayList<>();
            if (client.player == null || client.level == null) {
                return options;
            }
            HitResult hit = client.hitResult;
            if (hit instanceof EntityHitResult entity) {
                String type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getEntity().getType()).toString();
                options.add("@e[type=" + type + ",limit=1,sort=nearest]");
                options.add(entity.getEntity().getStringUUID());
                options.add(position(entity.getEntity().blockPosition()));
                options.add(type);
            } else if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = block.getBlockPos();
                options.add(position(pos));
                var state = client.level.getBlockState(pos);
                // The plain id first, since most commands only want that; the full state follows when there is one.
                options.add(BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
                String full = BlockStateParser.serialize(state);
                if (!options.contains(full)) {
                    options.add(full);
                }
            }
            options.add(position(client.player.blockPosition()));
            return options;
        });
    }

    private static String position(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
