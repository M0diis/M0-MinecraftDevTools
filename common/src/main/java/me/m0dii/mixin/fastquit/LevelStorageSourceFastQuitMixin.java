package me.m0dii.mixin.fastquit;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import me.m0dii.modules.fastquit.FastQuitManager;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.file.Path;

@Mixin(LevelStorageSource.class)
public abstract class LevelStorageSourceFastQuitMixin {
    /**
     * The world list treats a locked folder as "in use by another game" and refuses to play it. A world that is only
     * saving here is not: list it normally and let opening it wait.
     */
    @WrapOperation(method = "lambda$loadLevelSummaries$0", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/DirectoryLock;isLocked(Ljava/nio/file/Path;)Z"))
    private boolean m0dev$savingIsNotLocked(Path path, Operation<Boolean> original) {
        if (FastQuitManager.active() && FastQuitManager.anySaving() && FastQuitManager.saving(path).isPresent()) {
            return false;
        }
        return original.call(path);
    }
}
