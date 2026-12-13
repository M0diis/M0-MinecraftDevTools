package me.m0dii.mixin;

import me.m0dii.modules.seed.SeedExtractorModule;
import me.m0dii.modules.seed.cracker.SeedCracker;
import me.m0dii.modules.seed.cracker.config.Config;
import me.m0dii.modules.seed.cracker.cracker.DataAddedEvent;
import me.m0dii.modules.seed.cracker.cracker.HashedSeedData;
import me.m0dii.modules.seed.cracker.finder.FinderQueue;
import me.m0dii.modules.seed.cracker.finder.ReloadFinders;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Feeds the seed cracker: the chunks the server sends, and the hashed seed that comes with logging in and changing
 * dimension. Chunks that this mod puts there itself (the 3D map) are not data about the world and are skipped.
 */
@Mixin(ClientPacketListener.class)
public abstract class SeedCrackerPacketMixin {
    @Shadow
    private ClientLevel level;

    @Inject(method = "handleLevelChunkWithLight", at = @At("TAIL"))
    private void m0dev$crackerChunk(ClientboundLevelChunkWithLightPacket packet, CallbackInfo ci) {
        if (SeedExtractorModule.isCracking() && !SeedExtractorModule.isInjecting()) {
            FinderQueue.get().onChunkData(this.level, new ChunkPos(packet.x(), packet.z()));
        }
    }

    @Inject(method = "handleLogin", at = @At("TAIL"))
    private void m0dev$crackerLogin(ClientboundLoginPacket packet, CallbackInfo ci) {
        m0dev$newDimension(new HashedSeedData(packet.commonPlayerSpawnInfo().seed()));
    }

    @Inject(method = "handleRespawn", at = @At("TAIL"))
    private void m0dev$crackerRespawn(ClientboundRespawnPacket packet, CallbackInfo ci) {
        m0dev$newDimension(new HashedSeedData(packet.commonPlayerSpawnInfo().seed()));
    }

    @Unique
    private void m0dev$newDimension(HashedSeedData hashedSeed) {
        if (!SeedExtractorModule.isCracking()) {
            return;
        }
        DimensionType dimension = Minecraft.getInstance().level.dimensionType();
        ReloadFinders.reloadHeight(dimension.minY(), dimension.minY() + dimension.logicalHeight());
        SeedCracker.get().getDataStorage().addHashedSeedData(hashedSeed, DataAddedEvent.POKE_BIOMES);
    }
}
