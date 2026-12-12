package me.m0dii.mixin;

import me.m0dii.modules.map.GenerationMonitor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every block the world generator puts into a chunk ends up in a section, whether it came from a feature, an ore vein or
 * a structure; the world map's timeline records them there.
 */
@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionWriteMixin {
    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",
            at = @At("RETURN"))
    private void m0dev$written(int x, int y, int z, BlockState state, boolean lock, CallbackInfoReturnable<BlockState> cir) {
        GenerationMonitor.sectionWritten((LevelChunkSection) (Object) this, x, y, z, cir.getReturnValue(), state);
    }
}
