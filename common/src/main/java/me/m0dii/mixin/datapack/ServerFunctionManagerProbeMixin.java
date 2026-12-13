package me.m0dii.mixin.datapack;

import me.m0dii.modules.datapack.FunctionProbe;
import net.minecraft.server.ServerFunctionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerFunctionManager.class)
public abstract class ServerFunctionManagerProbeMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void m0dev$tickStart(CallbackInfo ci) {
        FunctionProbe.tickStart();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void m0dev$tickEnd(CallbackInfo ci) {
        FunctionProbe.tickEnd();
    }
}
