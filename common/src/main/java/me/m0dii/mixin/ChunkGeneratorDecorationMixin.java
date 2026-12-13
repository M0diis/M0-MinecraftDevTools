package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.m0dii.modules.map.GenerationMonitor;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the world map's timeline see the passes of the world generator's decoration. */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorDecorationMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"))
    private void m0dev$decorationStart(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
        GenerationMonitor.decorationStart(level, chunk);
    }

    /** Every feature and structure seeds the random with the pass it belongs to: the first one of a pass marks its start. */
    @WrapOperation(method = "applyBiomeDecoration", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/levelgen/WorldgenRandom;setFeatureSeed(JII)V"))
    private void m0dev$decorationStep(WorldgenRandom random, long seed, int index, int step, Operation<Void> original) {
        GenerationMonitor.decorationStep(step);
        original.call(random, seed, index, step);
    }

    @Inject(method = "applyBiomeDecoration", at = @At("RETURN"))
    private void m0dev$decorationEnd(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
        GenerationMonitor.decorationEnd();
    }
}
