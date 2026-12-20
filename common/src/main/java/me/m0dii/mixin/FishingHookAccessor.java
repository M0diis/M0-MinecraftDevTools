package me.m0dii.mixin;

import net.minecraft.world.entity.projectile.FishingHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(FishingHook.class)
public interface FishingHookAccessor {
    /** Synced from the server while a fish is on the line. */
    @Accessor("biting")
    boolean m0dev$isBiting();
}
