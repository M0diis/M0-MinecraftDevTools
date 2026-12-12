package me.m0dii;

import me.m0dii.modules.map.Terrain3DProbe;
import me.m0dii.modules.map.WorldMapModule;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Opens the world map in 3D and checks that terrain is generated and drawn. */
public final class Terrain3DTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("M0DEV_GAMETESTS") == null || !GameTestFilter.enabled("terrain3d")) {
            return;
        }
        try (TestSingleplayerContext singleplayer = context.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(settings -> {
                    settings.setSeed("m0dev-structures");
                    settings.setGenerateStructures(true);
                })
                .create()) {
            singleplayer.getConnection().waitForChunksRender();
            context.runOnClient(client -> WorldMapModule.INSTANCE.setEnabled(true));
            context.runOnClient(client -> WorldMapModule.INSTANCE.open());
            context.waitTicks(10);
            context.runOnClient(client -> WorldMapModule.INSTANCE.setStructures(true));
            context.clickScreenButton("3D: OFF");
            for (int i = 0; i < 5; i++) {
                context.waitTicks(60);
                System.out.println("[Terrain3D] " + Terrain3DProbe.stats());
            }
            // Looking up from the ground shows the structure poles.
            context.getInput().setCursorPos(1280, 720);
            context.waitTick();
            context.getInput().holdMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTick();
            context.getInput().setCursorPos(1280, 420);
            context.waitTicks(3);
            context.getInput().releaseMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(10);
            context.takeScreenshot("terrain3d-a");
            context.getInput().scroll(5);
            context.waitTicks(60);
            context.takeScreenshot("terrain3d-b");
            System.out.println("[Terrain3D] final " + Terrain3DProbe.stats());
            // A right click on the terrain opens a menu with the block under it.
            context.getInput().setCursorPos(500, 380);
            context.waitTick();
            context.getInput().pressMouse(com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT);
            context.waitTicks(10);
            context.takeScreenshot("terrain3d-menu");
            // Radii can be changed on the fly.
            context.clickScreenButton("View: 16");
            context.waitTicks(120);
            System.out.println("[Terrain3D] after radius change " + Terrain3DProbe.stats());
            // Flying far and fast must not leave holes behind once the chunks have come.
            for (int i = 0; i < 6; i++) {
                context.getInput().scroll(8);
                context.waitTicks(20);
            }
            context.waitTicks(400);
            int holes = Terrain3DProbe.holes();
            System.out.println("[Terrain3D] holes after flying: " + holes + " " + Terrain3DProbe.stats());
            context.takeScreenshot("terrain3d-fly");
            if (holes > 0) {
                throw new AssertionError(holes + " chunks within the view are missing");
            }
            // Leaving 3D must give the world around the player back.
            context.clickScreenButton("3D: ON");
            context.waitTicks(40);
            context.takeScreenshot("terrain3d-c");
            context.runOnClient(client -> client.gui.setScreen(null));
            context.waitTicks(80);
            context.takeScreenshot("terrain3d-d");
        }
    }
}
