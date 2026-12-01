package me.m0dii.mixin;

import net.minecraft.world.level.BaseSpawner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The spawner ranges, which the client receives with the block entity but cannot ask for. */
@Mixin(BaseSpawner.class)
public interface BaseSpawnerAccessor {
    @Accessor("requiredPlayerRange")
    int m0dev$requiredPlayerRange();

    @Accessor("spawnRange")
    int m0dev$spawnRange();
}
