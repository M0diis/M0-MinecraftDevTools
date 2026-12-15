package me.m0dii.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.platform.Window;
import me.m0dii.layout.ClientViewport;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The projection's aspect ratio (and the frustum used for culling) must follow the client layout's game view,
 * not the whole window, or the world would be stretched into the smaller rectangle.
 */
@Mixin(Camera.class)
public abstract class CameraViewportMixin {
    @WrapOperation(
            method = {"update", "createProjectionMatrixForCulling"},
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getWidth()I")
    )
    private int m0dev$viewportWidth(Window window, Operation<Integer> original) {
        ClientViewport.Rect rect = ClientViewport.current();
        return rect != null ? rect.width() : original.call(window);
    }

    @WrapOperation(
            method = {"update", "createProjectionMatrixForCulling"},
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getHeight()I")
    )
    private int m0dev$viewportHeight(Window window, Operation<Integer> original) {
        ClientViewport.Rect rect = ClientViewport.current();
        return rect != null ? rect.height() : original.call(window);
    }
}
