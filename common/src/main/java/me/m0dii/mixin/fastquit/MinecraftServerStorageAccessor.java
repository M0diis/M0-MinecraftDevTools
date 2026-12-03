package me.m0dii.mixin.fastquit;

import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(MinecraftServer.class)
public interface MinecraftServerStorageAccessor {
    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess m0dev$storageSource();
}
