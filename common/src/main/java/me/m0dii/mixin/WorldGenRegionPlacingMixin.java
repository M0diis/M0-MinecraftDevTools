package me.m0dii.mixin;

import me.m0dii.modules.map.GenerationMonitor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.function.Supplier;

/** The generator names what it is placing before each feature; the timeline shows it. */
@Mixin(WorldGenRegion.class)
public abstract class WorldGenRegionPlacingMixin {
    @Inject(method = "setCurrentlyGenerating", at = @At("HEAD"))
    private void m0dev$placing(Supplier<String> what, CallbackInfo ci) {
        GenerationMonitor.placing((WorldGenRegion) (Object) this, what);
    }

    /** The block a feature is about to place over: with the block placed, it is one write of the generator. */
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"))
    private void m0dev$writeStart(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        GenerationMonitor.regionWriteStart((WorldGenRegion) (Object) this, pos);
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("RETURN"))
    private void m0dev$writeEnd(BlockPos pos, BlockState state, int flags, int depth, CallbackInfoReturnable<Boolean> cir) {
        GenerationMonitor.regionWriteEnd((WorldGenRegion) (Object) this, pos, state);
    }
}
