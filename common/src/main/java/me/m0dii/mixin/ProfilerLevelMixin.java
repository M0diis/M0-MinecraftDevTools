package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.m0dii.modules.profiler.ProfilerHooks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;


/** Times block entities on both sides, and whole levels and non-passenger entities on the server. */
@Mixin(Level.class)
public abstract class ProfilerLevelMixin {
    @WrapOperation(method = "tickBlockEntities",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"))
    private void m0dev$timeBlockEntity(TickingBlockEntity ticker, Operation<Void> original) {
        Level self = (Level) (Object) this;
        if (!ProfilerHooks.active(self)) {
            original.call(ticker);
            return;
        }
        long start = System.nanoTime();
        try {
            original.call(ticker);
        } finally {
            ProfilerHooks.blockEntityTicked(self, ticker, start);
        }
    }
}
