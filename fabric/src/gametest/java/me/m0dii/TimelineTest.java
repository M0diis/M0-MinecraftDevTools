package me.m0dii;

import me.m0dii.modules.map.Terrain3DProbe;
import me.m0dii.modules.map.WorldMapModule;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** The 3D map's timeline over ground that has never been generated: the passes are seen and can be looked at. */
public final class TimelineTest implements FabricClientGameTest {
    @Override
    public void runTest(ClientGameTestContext context) {
        if (System.getenv("M0DEV_GAMETESTS") == null || !GameTestFilter.enabled("timeline")) {
            return;
        }
        try (TestSingleplayerContext singleplayer = context.worldBuilder()
                .setUseConsistentSettings(false)
                .adjustSettings(settings -> {
                    settings.setSeed("20261209");
                    settings.setGenerateStructures(true);
                    settings.setAllowCommands(true);
                })
                .create()) {
            singleplayer.getConnection().waitForChunksRender();
            // Far from the spawn: chunks nobody has generated yet.
            singleplayer.getServer().runCommand("gamemode spectator @p");
            singleplayer.getServer().runCommand("tp @p 6000 150 6000");
            context.waitTicks(120);
            context.runOnClient(client -> WorldMapModule.INSTANCE.setEnabled(true));
            context.runOnClient(client -> WorldMapModule.INSTANCE.open());
            context.waitTicks(10);
            context.clickScreenButton("3D: OFF");
            // Far from the player, whose own surroundings the server sends: only the 3D map makes chunks here.
            context.waitTicks(40);
            context.runOnClient(client -> Terrain3DProbe.jumpCamera(6900, 6900));
            context.waitTicks(500);
            System.out.println("[Timeline] " + Terrain3DProbe.timeline());
            System.out.println("[Timeline] looking at " + context.computeOnClient(client -> Terrain3DProbe.lookAtTrees()));
            context.waitTicks(200);
            context.takeScreenshot("timeline-final");
            System.out.println("[Timeline] chunk says: " + context.computeOnClient(client -> Terrain3DProbe.describeTarget()));
            System.out.println("[Timeline] client leaves final " + context.computeOnClient(client -> Terrain3DProbe.clientLeaves(Terrain3DProbe.targetX(), Terrain3DProbe.targetZ())));
            Terrain3DProbe.setStage(0);
            context.waitTicks(110);
            System.out.println("[Timeline] client leaves at terrain " + context.computeOnClient(client ->
                    Terrain3DProbe.clientLeaves(Terrain3DProbe.targetX(), Terrain3DProbe.targetZ())));
            context.takeScreenshot("timeline-terrain");
            Terrain3DProbe.setStage(10);
            context.waitTicks(110);
            System.out.println("[Timeline] client leaves at vegetation " + context.computeOnClient(client -> Terrain3DProbe.clientLeaves(Terrain3DProbe.targetX(), Terrain3DProbe.targetZ())));
            context.takeScreenshot("timeline-vegetation");
            Terrain3DProbe.setStage(12);
            context.waitTicks(110);
            context.takeScreenshot("timeline-back");
            // Passes one by one: hiding only the surface structures takes the buildings away and nothing else.
            int[] structures = context.computeOnClient(client -> Terrain3DProbe.lookAtPass(3));
            System.out.println("[Timeline] structures chunk " + (structures == null ? "none" : structures[0] + "," + structures[1]));
            context.waitTicks(200);
            int whole = context.computeOnClient(client -> Terrain3DProbe.solidBlocks());
            context.takeScreenshot("timeline-structures-shown");
            context.runOnClient(client -> Terrain3DProbe.togglePass(3));
            context.waitTicks(110);
            int without = context.computeOnClient(client -> Terrain3DProbe.solidBlocks());
            context.takeScreenshot("timeline-structures-hidden");
            System.out.println("[Timeline] solid blocks: whole " + whole + ", without surface structures " + without);
            context.runOnClient(client -> Terrain3DProbe.togglePass(3));
            int[] lakes = context.computeOnClient(client -> Terrain3DProbe.lookAtPass(1));
            context.waitTicks(200);
            int lavaWhole = context.computeOnClient(client -> Terrain3DProbe.lava());
            context.runOnClient(client -> Terrain3DProbe.togglePass(1));
            context.waitTicks(110);
            int lavaWithout = context.computeOnClient(client -> Terrain3DProbe.lava());
            System.out.println("[Timeline] lava in chunk " + (lakes == null ? "none" : lakes[0] + "," + lakes[1]) + ": whole " + lavaWhole + ", without lakes " + lavaWithout);
        }
    }
}
