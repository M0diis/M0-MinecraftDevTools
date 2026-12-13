package me.m0dii.modules.datapack;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.context.ContextChain;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import me.m0dii.modules.selectorxray.SelectorXrayModule;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.Scoreboard;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** The editor's view of a singleplayer (or LAN host) world. All game access happens on the game's threads. */
public final class IntegratedDatapackGame implements DatapackGame {
    private volatile IntegratedServer server;
    private final Path datapacks;
    private final String worldName;
    private final int[] packFormat;

    /** Must be created on the client thread. */
    public IntegratedDatapackGame(IntegratedServer server) {
        this.server = server;
        this.datapacks = server.getWorldPath(LevelResource.DATAPACK_DIR).toAbsolutePath().normalize();
        this.worldName = server.getWorldData().getLevelName();
        var format = SharedConstants.getCurrentVersion().packVersion(PackType.SERVER_DATA);
        this.packFormat = new int[]{format.major(), format.minor()};
    }

    @Override
    public Path datapacksDir() {
        return datapacks;
    }

    @Override
    public String worldName() {
        return worldName;
    }

    @Override
    public int[] packFormat() {
        return packFormat.clone();
    }

    /** Leaving a world and joining it again starts a new server; a window left open follows it. */
    private void rebind() {
        IntegratedServer current = Minecraft.getInstance().getSingleplayerServer();
        if (current != null && current != server && current.isRunning()
                && current.getWorldPath(LevelResource.DATAPACK_DIR).toAbsolutePath().normalize().equals(datapacks)) {
            server = current;
        }
    }

    private <T> CompletableFuture<T> onServer(Function<MinecraftServer, T> task) {
        rebind();
        if (Minecraft.getInstance().getSingleplayerServer() != server || !server.isRunning()) {
            return CompletableFuture.failedFuture(new IllegalStateException("That world is no longer open."));
        }
        return server.submit(() -> task.apply(server));
    }

    private ServerPlayer host() {
        var client = Minecraft.getInstance().player;
        ServerPlayer player = client == null ? null : server.getPlayerList().getPlayer(client.getUUID());
        if (player == null) {
            throw new IllegalStateException("The player is not in the world.");
        }
        return player;
    }

    @Override
    public CompletableFuture<List<Error>> check(List<String> commands) {
        return onServer(s -> DatapackServer.check(s, commands));
    }

    @Override
    public CompletableFuture<List<Completion>> complete(String command, int cursor) {
        return onServer(s -> DatapackServer.complete(s, command, cursor)).thenCompose(future -> future);
    }

    @Override
    public CompletableFuture<List<String>> reload() {
        return onServer(s -> DatapackServer.reload(s, host())).thenCompose(future -> future);
    }

    @Override
    public CompletableFuture<List<String>> run(List<String> commands) {
        return onServer(s -> DatapackServer.run(s, host(), commands));
    }

    @Override
    public CompletableFuture<List<WatchRow>> watch(Set<String> objectives, Set<String> storages) {
        return onServer(s -> DatapackServer.watch(s, objectives, storages));
    }

    @Override
    public List<String> registryIds(String registry) {
        // Registries do not change while the world runs, so they can be read from the UI thread.
        rebind();
        return DatapackServer.registryIds(server.registryAccess(), registry);
    }

    @Override
    public CompletableFuture<Profile> profiling(boolean on, boolean reset) {
        return onServer(s -> {
            FunctionProbe.set(on, reset);
            return FunctionProbe.snapshot();
        });
    }

    @Override
    public CompletableFuture<List<ObjectiveView>> scoreboard() {
        return onServer(ScoreTracker::snapshot);
    }

    @Override
    public CompletableFuture<Void> scoreTracking(boolean on, boolean reset) {
        return onServer(s -> {
            ScoreTracker.set(s, on, reset);
            return null;
        });
    }

    @Override
    public CompletableFuture<List<ScoreEvent>> scoreEvents(long id) {
        return onServer(s -> ScoreTracker.after(id));
    }

    @Override
    public CompletableFuture<Void> xrayOff() {
        return ClientAssets.xrayOff();
    }

    @Override
    public CompletableFuture<Profile> profile() {
        return onServer(s -> FunctionProbe.snapshot());
    }

    @Override
    public CompletableFuture<List<String>> dataIds(String folder) {
        return onServer(s -> DatapackServer.dataIds(s, folder));
    }

    @Override
    public CompletableFuture<String> dataText(String folder, String id) {
        return onServer(s -> DatapackServer.dataText(s, folder, id));
    }

    @Override
    public CompletableFuture<List<String>> validate(String relativePath, String json) {
        return onServer(s -> DatapackServer.validate(s, relativePath, json));
    }

    @Override
    public CompletableFuture<List<String>> fieldHints(String relativePath, String objectPath, String type) {
        return onServer(s -> DatapackServer.fieldHints(s, relativePath, objectPath, type));
    }

    @Override
    public CompletableFuture<byte[]> dataBytes(String folder, String id, String extension) {
        return onServer(s -> DatapackServer.dataBytes(s, folder, id, extension));
    }

    @Override
    public CompletableFuture<String> resourcePackState(String folderName) {
        return ClientAssets.resourcePackState(folderName);
    }

    @Override
    public CompletableFuture<String> enableResourcePack(String folderName) {
        return ClientAssets.enableResourcePack(folderName);
    }

    @Override
    public Path resourcePacksDir() {
        return ClientAssets.resourcePacksDir();
    }

    @Override
    public int[] resourcePackFormat() {
        return ClientAssets.resourcePackFormat();
    }

    @Override
    public CompletableFuture<List<String>> assetIds(String folder, String extension) {
        return ClientAssets.assetIds(folder, extension);
    }

    @Override
    public CompletableFuture<byte[]> assetBytes(String folder, String id, String extension) {
        return ClientAssets.assetBytes(folder, id, extension);
    }

    @Override
    public byte[] icon(String id) {
        return ClientAssets.icon(id);
    }

    @Override
    public String elementsDir(String registry) {
        return DatapackServer.elementsDir(registry);
    }

    @Override
    public List<String> registryNames() {
        rebind();
        return DatapackServer.registryNames(server.registryAccess());
    }

    @Override
    public List<String> tagIds(String registry) {
        rebind();
        return DatapackServer.tagIds(server.registryAccess(), registry);
    }

    @Override
    public List<String> tagMembers(String registry, String tag) {
        rebind();
        return DatapackServer.tagMembers(server.registryAccess(), registry, tag);
    }

    @Override
    public CompletableFuture<List<String>> xray(String selector) {
        return onServer(s -> SelectorXrayModule.INSTANCE.show(s, host(), selector));
    }

    @Override
    public CompletableFuture<List<String>> crosshair() {
        return ClientAssets.crosshair();
    }

}
