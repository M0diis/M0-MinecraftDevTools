package me.m0dii.mixin;

import me.m0dii.modules.recorder.RecorderModule;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lets the Action Recorder see clicks in containers and the inventory. */
@Mixin(MultiPlayerGameMode.class)
public class RecorderContainerClickMixin {
    @Inject(method = "handleContainerInput", at = @At("HEAD"))
    private void m0dev$recordClick(int containerId, int slot, int button, ContainerInput type, Player player,
                                   CallbackInfo ci) {
        RecorderModule.INSTANCE.onContainerClick(slot, button, type);
    }
}
