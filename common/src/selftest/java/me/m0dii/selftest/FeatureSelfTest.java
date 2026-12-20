package me.m0dii.selftest;

import me.m0dii.modules.autoreplant.AutoReplantModule;
import me.m0dii.modules.autoreplenish.AutoReplenishModule;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.guide.Guide;
import me.m0dii.modules.guide.GuideScreen;
import me.m0dii.modules.inventorytools.InventoryActions;
import me.m0dii.modules.inventorytools.InventoryToolsModule;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.recipes.RecipeLookupModule;
import me.m0dii.modules.recipes.RecipeScreen;
import me.m0dii.modules.screenshots.ScreenshotsScreen;
import me.m0dii.modules.tweaks.TweaksModule;
import me.m0dii.utils.ModConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static me.m0dii.selftest.SelfTest.mc;
import static me.m0dii.selftest.SelfTest.pause;
import static me.m0dii.selftest.SelfTest.require;
import static me.m0dii.selftest.SelfTest.run;
import static me.m0dii.selftest.SelfTest.screenshot;
import static me.m0dii.selftest.SelfTest.server;
import static me.m0dii.selftest.SelfTest.setScreen;

/** The guide, the welcome message, inventory tools, the automation helpers and the new screens. */
final class FeatureSelfTest {
    private static BlockPos base;

    private FeatureSelfTest() {
    }

    static void plan() {
        screens();
        inventoryTools();
        replenish();
        replant();
        safeWalk();
    }

    private static void screens() {
        run("~guide", () -> setScreen(new GuideScreen(null)));
        pause(5);
        run("~guide shot", () -> screenshot("guide"));
        run("every guide topic draws", () -> {
            GuideScreen guide = (GuideScreen) mc().gui.screen();
            require(GuideScreen.topics().size() > 15, "topics " + GuideScreen.topics().size());
            GuideScreen.topics().forEach(topic -> guide.show(topic.id()));
            guide.show("sorting");
        });
        pause(5);
        run("~guide topic shot", () -> screenshot("guide-sorting"));
        run("~commands topic", () -> ((GuideScreen) mc().gui.screen()).show("worldedit"));
        pause(5);
        run("~commands shot", () -> screenshot("guide-commands"));
        run("the guide has every picture it shows", () -> GuideScreen.topics().stream()
                .filter(topic -> topic.shots() != null)
                .flatMap(topic -> topic.shots().stream())
                .forEach(shot -> require(mc().getResourceManager().getResource(shot.texture()).isPresent(),
                        "missing " + shot.image())));
        run("arrows step through a picture and it enlarges", () -> {
            GuideScreen guide = (GuideScreen) mc().gui.screen();
            guide.show("module_browser");
            guide.keyPressed(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT,
                    com.mojang.blaze3d.platform.InputConstants.KEY_RIGHT, 0));
        });
        pause(5);
        run("~guide picture shot", () -> screenshot("guide-picture"));
        run("~zoom", () -> ((GuideScreen) mc().gui.screen()).zoom(true));
        pause(5);
        run("~zoom shot", () -> screenshot("guide-zoom"));
        run("~recipes", () -> setScreen(new RecipeScreen(null, Items.CHEST, false)));
        pause(5);
        run("the recipe screen knows how a chest is made", () -> require(
                ((RecipeScreen) mc().gui.screen()).recipeCount() > 0, "no recipe"));
        run("~recipe shot", () -> screenshot("recipes"));
        run("~gallery", () -> setScreen(new ScreenshotsScreen(null)));
        pause(20);
        run("the gallery lists screenshots", () -> require(((ScreenshotsScreen) mc().gui.screen()).count() > 0,
                "none"));
        run("~gallery shot", () -> screenshot("gallery"));
        run("~browser open button", () -> setScreen(new ModuleBrowserScreen(null, RecipeLookupModule.INSTANCE)));
        pause(5);
        run("~browser open shot", () -> screenshot("browser-open"));
        run("~welcome", () -> {
            setScreen(null);
            mc().player.sendSystemMessage(Guide.welcome());
        });
        pause(5);
        run("~welcome shot", () -> screenshot("welcome"));
        run("~guide command", () -> mc().player.connection.sendCommand("m0guide"));
        pause(5);
        run("/m0guide opens the guide", () -> require(mc().gui.screen() instanceof GuideScreen,
                String.valueOf(mc().gui.screen())));
        run("~canvas", () -> setScreen(new MacroWorkbenchScreen(null, MacroWorkbenchScreen.Tab.CANVAS)));
        pause(10);
        run("an untouched canvas closes without asking", () -> {
            mc().gui.screen().onClose();
            require(mc().gui.screen() == null, String.valueOf(mc().gui.screen()));
        });
    }

    private static int count(int menuSlot) {
        return mc().player.containerMenu.getSlot(menuSlot).getItem().getCount();
    }

    private static Slot inventorySlot(int index) {
        return mc().player.containerMenu.slots.stream()
                .filter(slot -> slot.container instanceof Inventory && slot.getContainerSlot() == index)
                .findFirst().orElseThrow();
    }

    private static void inventoryTools() {
        run("~chest", () -> {
            server("gamemode survival @a");
            server("clear @a");
            base = mc().player.blockPosition();
            server("execute at @a run fill ~-2 ~ ~-2 ~2 ~2 ~3 minecraft:air");
            server("execute at @a run fill ~-2 ~-1 ~-2 ~2 ~-1 ~3 minecraft:stone");
            server("execute at @a run setblock ~2 ~ ~ minecraft:chest{Items:["
                    + "{Slot:3b,id:'minecraft:dirt',count:3},{Slot:7b,id:'minecraft:apple',count:2},"
                    + "{Slot:12b,id:'minecraft:dirt',count:5}]}");
            server("item replace entity @a inventory.0 with minecraft:dirt 10");
            server("item replace entity @a inventory.1 with minecraft:stick 4");
            server("item replace entity @a inventory.2 with minecraft:dirt 6");
            InventoryToolsModule.INSTANCE.setEnabled(true);
        });
        pause(20);
        run("~open chest", () -> {
            BlockPos chest = base.offset(2, 0, 0);
            mc().gameMode.useItemOn(mc().player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
        });
        pause(20);
        run("~sort", () -> InventoryActions.sort(mc().player.containerMenu, false));
        pause(20);
        run("sorting merges and packs a chest", () -> require(count(0) + count(1) == 10 && count(2) == 0,
                "counts " + count(0) + " " + count(1) + " " + count(2)));
        run("~lock and store", () -> {
            InventoryToolsModule.INSTANCE.toggleLock(inventorySlot(11));
            InventoryActions.store(mc().player.containerMenu);
        });
        pause(20);
        run("store leaves locked slots and unrelated items", () -> {
            require(inventorySlot(9).getItem().isEmpty(), "dirt was not stored");
            require(inventorySlot(10).getItem().is(Items.STICK), "the stick left");
            require(inventorySlot(11).getItem().getCount() == 6, "the locked stack moved");
        });
        run("~chest shot", () -> screenshot("inventory-tools"));
        run("~unlock and close", () -> {
            InventoryToolsModule.INSTANCE.toggleLock(inventorySlot(11));
            mc().player.closeContainer();
            InventoryToolsModule.INSTANCE.setEnabled(false);
        });
        pause(10);
    }

    private static void replenish() {
        run("~one dirt in hand", () -> {
            server("clear @a");
            server("item replace entity @a hotbar.0 with minecraft:dirt 1");
            server("item replace entity @a inventory.3 with minecraft:dirt 5");
            mc().player.getInventory().setSelectedSlot(0);
            AutoReplenishModule.INSTANCE.setEnabled(true);
        });
        pause(10);
        run("~use", () -> mc().options.keyUse.setDown(true));
        pause(2);
        run("~used up", () -> {
            mc().options.keyUse.setDown(false);
            server("item replace entity @a hotbar.0 with minecraft:air");
        });
        pause(10);
        run("auto replenish refills the hand", () -> {
            ItemStack held = mc().player.getInventory().getItem(0);
            require(held.is(Items.DIRT), "hand holds " + held);
            AutoReplenishModule.INSTANCE.setEnabled(false);
        });
    }

    private static void replant() {
        run("~wheat", () -> {
            base = mc().player.blockPosition();
            server("clear @a");
            server("item replace entity @a hotbar.2 with minecraft:wheat_seeds 4");
            server("execute at @a run setblock ~ ~-1 ~1 minecraft:farmland");
            server("execute at @a run setblock ~ ~ ~1 minecraft:wheat[age=7]");
            server("tp @a " + (base.getX() + 0.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " 0 50");
            mc().player.getInventory().setSelectedSlot(0);
            AutoReplantModule.INSTANCE.setEnabled(true);
        });
        pause(20);
        run("~break", () -> mc().options.keyAttack.setDown(true));
        pause(8);
        run("~release", () -> mc().options.keyAttack.setDown(false));
        pause(10);
        run("auto replant sows the harvested crop", () -> {
            var state = mc().level.getBlockState(base.offset(0, 0, 1));
            require(state.is(Blocks.WHEAT) && ((CropBlock) state.getBlock()).getAge(state) == 0, state.toString());
            AutoReplantModule.INSTANCE.setEnabled(false);
        });
    }

    private static void safeWalk() {
        run("~pillar", () -> {
            base = mc().player.blockPosition().above(30);
            server("setblock " + base.getX() + " " + (base.getY() - 1) + " " + base.getZ() + " minecraft:stone");
            server("tp @a " + (base.getX() + 0.5) + " " + base.getY() + " " + (base.getZ() + 0.5) + " 0 0");
            TweaksModule.INSTANCE.setEnabled(true);
            ModConfig.tweaksSafeWalk = true;
            ModConfig.tweaksInstantRespawn = true;
        });
        pause(20);
        run("~walk", () -> mc().options.keyUp.setDown(true));
        pause(30);
        run("safe walk stays on the block", () -> {
            mc().options.keyUp.setDown(false);
            require(mc().player.getY() > base.getY() - 0.5, "fell to " + mc().player.getY());
        });
        run("~die", () -> server("kill @a"));
        pause(30);
        run("instant respawn skips the death screen", () -> {
            require(mc().player.isAlive() && mc().gui.screen() == null, String.valueOf(mc().gui.screen()));
            ModConfig.tweaksSafeWalk = false;
            ModConfig.tweaksInstantRespawn = false;
            server("gamemode creative @a");
        });
        pause(10);
    }
}
