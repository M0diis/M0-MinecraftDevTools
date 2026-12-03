package me.m0dii.mixin.fastquit;

import me.m0dii.modules.fastquit.FastQuitManager;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldOpenFlows.class)
public abstract class WorldOpenFlowsFastQuitMixin {
    @Shadow
    @Final
    private LevelStorageSource levelSource;

    /** A world that is still saving cannot be opened yet: wait for it (and for others when only one may run). */
    @Inject(method = "openWorld(Ljava/lang/String;Ljava/lang/Runnable;)V", at = @At("HEAD"))
    private void m0dev$waitForSave(String levelId, Runnable onFail, CallbackInfo ci) {
        if (FastQuitManager.active()) {
            FastQuitManager.waitBeforeOpening(this.levelSource, levelId);
        }
    }
}
