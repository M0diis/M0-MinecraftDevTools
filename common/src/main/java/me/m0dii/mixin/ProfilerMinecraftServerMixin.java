package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import me.m0dii.modules.profiler.ProfilerHooks;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.BooleanSupplier;

/** Measures one whole server tick, so that reports can show how much of it the sampled entities explain. */
@Mixin(MinecraftServer.class)
public abstract class ProfilerMinecraftServerMixin {
    @WrapMethod(method = "tickServer")
    private void m0dev$timeServerTick(BooleanSupplier haveTime, Operation<Void> original) {
        if (!ProfilerHooks.serverActive()) {
            original.call(haveTime);
            return;
        }
        long start = System.nanoTime();
        try {
            original.call(haveTime);
        } finally {
            ProfilerHooks.serverTickEnded(System.nanoTime() - start);
        }
    }
}
