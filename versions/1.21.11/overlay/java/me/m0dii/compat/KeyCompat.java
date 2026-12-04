package me.m0dii.compat;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;

/** 26.x asks for a key without a window; 1.21.11 wants the window. */
public final class KeyCompat {
    private KeyCompat() {
    }

    public static boolean isKeyDown(int key) {
        return InputConstants.isKeyDown(Minecraft.getInstance().getWindow(), key);
    }
}
