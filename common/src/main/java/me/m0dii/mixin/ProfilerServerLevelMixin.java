package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.m0dii.modules.profiler.ProfilerHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.BooleanSupplier;

/** Times non-passenger entities (riders are counted with their vehicle) and the whole tick of each dimension. */
@Mixin(ServerLevel.class)
public abstract class ProfilerServerLevelMixin {
    @WrapMethod(method = "tickNonPassenger")
    private void m0dev$timeEntity(Entity entity, Operation<Void> original) {
        if (!ProfilerHooks.serverActive()) {
            original.call(entity);
            return;
        }
        long start = System.nanoTime();
        try {
            original.call(entity);
        } finally {
            ProfilerHooks.entityTicked((ServerLevel) (Object) this, entity, start);
        }
    }

    @WrapMethod(method = "tick")
    private void m0dev$timeLevel(BooleanSupplier haveTime, Operation<Void> original) {
        if (!ProfilerHooks.serverActive()) {
            original.call(haveTime);
            return;
        }
        long start = System.nanoTime();
        try {
            original.call(haveTime);
        } finally {
            ProfilerHooks.levelTicked((ServerLevel) (Object) this, start);
        }
    }
}
