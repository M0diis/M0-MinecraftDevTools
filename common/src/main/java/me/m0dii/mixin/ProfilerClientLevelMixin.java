package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.m0dii.modules.profiler.ProfilerHooks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.BooleanSupplier;

/** The client side of the profiler: what the client spends ticking the entities and block entities it knows about. */
@Mixin(ClientLevel.class)
public abstract class ProfilerClientLevelMixin {
    @WrapMethod(method = "tickNonPassenger")
    private void m0dev$timeEntity(Entity entity, Operation<Void> original) {
        if (!ProfilerHooks.clientActive()) {
            original.call(entity);
            return;
        }
        long start = System.nanoTime();
        try {
            original.call(entity);
        } finally {
            ProfilerHooks.entityTicked((ClientLevel) (Object) this, entity, start);
        }
    }

    /** The level tick doubles as the client's "tick", since only that part is profiled. */
    @WrapMethod(method = "tick")
    private void m0dev$timeLevel(BooleanSupplier haveTime, Operation<Void> original) {
        if (!ProfilerHooks.clientActive()) {
            original.call(haveTime);
            return;
        }
        long start = System.nanoTime();
        try {
            original.call(haveTime);
        } finally {
            long elapsed = System.nanoTime() - start;
            ProfilerHooks.levelTicked((ClientLevel) (Object) this, start);
            ProfilerHooks.clientTickEnded(elapsed);
        }
    }
}
