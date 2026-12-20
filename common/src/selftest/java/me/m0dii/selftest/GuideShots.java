package me.m0dii.selftest;

import me.m0dii.modules.Module;
import me.m0dii.modules.chat.SecondaryChatModule;
import me.m0dii.modules.macros.hud.MacroHudModule;
import me.m0dii.modules.uiutilities.UiUtilitiesModule;
import org.lwjgl.sdl.SDLMouse;
import java.util.ArrayList;
import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.clickgui.ClickHudModule;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.inventorytools.InventoryToolsModule;
import me.m0dii.modules.macros.MacroDataHandler;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.map.WorldMapScreen;
import me.m0dii.modules.recipes.RecipeScreen;
import me.m0dii.modules.zoom.ZoomModule;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Supplier;

import static me.m0dii.selftest.SelfTest.mc;
import static me.m0dii.selftest.SelfTest.pause;
import static me.m0dii.selftest.SelfTest.run;
import static me.m0dii.selftest.SelfTest.screenshot;
import static me.m0dii.selftest.SelfTest.server;
import static me.m0dii.selftest.SelfTest.setScreen;

/**
 * Takes the pictures the in-game guide shows, with {@code -Pm0only=guide}. They are written to the run folder as
 * {@code selftest-guide-*.png}; copy them to {@code assets/m0-dev-tools/textures/guide/} after a UI change.
 */
final class GuideShots {
    private static BlockPos chest;

    private GuideShots() {
    }

    static void plan() {
        List<Module> noisy = List.of(UiUtilitiesModule.INSTANCE, MacroHudModule.INSTANCE, SecondaryChatModule.INSTANCE);
        List<Boolean> wasOn = new ArrayList<>();
        run("~guide shot window", () -> {
            noisy.forEach(module -> {
                wasOn.add(module.isEnabled());
                module.setEnabled(false);
            });
            mc().getWindow().setWindowed(1280, 720);
            mc().options.guiScale().set(2);
            mc().resizeGui();
            server("clear @a");
            server("item replace entity @a hotbar.0 with minecraft:diamond_pickaxe");
            server("item replace entity @a hotbar.1 with minecraft:oak_planks 32");
            server("item replace entity @a hotbar.2 with minecraft:torch 48");
            server("item replace entity @a inventory.0 with minecraft:diamond 7");
            server("item replace entity @a inventory.1 with minecraft:shulker_box[container=[{slot:0,item:{id:'minecraft:diamond'}}]]");
            server("item replace entity @a inventory.2 with minecraft:bread 12");
            server("item replace entity @a inventory.3 with minecraft:stick 9");
            chest = mc().player.blockPosition().offset(2, 0, 0);
            server("setblock " + chest.getX() + " " + chest.getY() + " " + chest.getZ() + " minecraft:chest{Items:["
                    + "{Slot:0b,id:'minecraft:iron_ingot',count:24},{Slot:1b,id:'minecraft:diamond',count:3},"
                    + "{Slot:4b,id:'minecraft:apple',count:8},{Slot:10b,id:'minecraft:oak_log',count:40},"
                    + "{Slot:13b,id:'minecraft:bread',count:5},{Slot:19b,id:'minecraft:coal',count:61}]}");
            MacroDataHandler.addMacro("guide_home", "Go home", List.of("/home"), InputConstants.KEY_G, "", 0, false);
            MacroDataHandler.addMacro("guide_day", "Make it day", List.of("/time set day", "/weather clear"),
                    InputConstants.KEY_Y, "", 0, false);
        });
        run("~scenery", () -> {
            // Something to see on the map and behind the HUD.
            server("execute at @a run fill ~8 ~-1 ~-40 ~60 ~-1 ~10 minecraft:grass_block");
            server("execute at @a run fill ~-70 ~-1 ~-20 ~-25 ~-1 ~60 minecraft:water");
            server("execute at @a run fill ~-20 ~-1 ~20 ~50 ~-1 ~26 minecraft:stone_bricks");
            server("execute at @a run fill ~14 ~-1 ~34 ~40 ~-1 ~60 minecraft:oak_leaves");
            server("execute at @a run fill ~-20 ~-1 ~-60 ~4 ~-1 ~-30 minecraft:snow_block");
        });
        pause(60);
        shot("browser", () -> new ModuleBrowserScreen(null, ZoomModule.INSTANCE));
        run("~clickhud", () -> {
            setScreen(null);
            ClickHudModule.INSTANCE.getRenderer().toggle();
        });
        settle("clickhud");
        run("~clickhud off", () -> {
            ClickHudModule.INSTANCE.getRenderer().toggle();
            InventoryToolsModule.INSTANCE.setEnabled(true);
            mc().gameMode.useItemOn(mc().player, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(chest), Direction.UP, chest, false));
        });
        settle("chest");
        run("~inventory", () -> {
            mc().player.closeContainer();
            InventoryToolsModule.INSTANCE.setEnabled(false);
            server("gamemode survival @a");
        });
        pause(20);
        run("~container search", () -> {
            setScreen(new InventoryScreen(mc().player));
            mc().gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_F, InputConstants.KEY_F,
                    InputConstants.MOD_CONTROL));
            for (char c : "diamond".toCharArray()) {
                mc().gui.screen().charTyped(new CharacterEvent(c));
            }
        });
        settle("search");
        run("~creative", () -> {
            setScreen(null);
            server("gamemode creative @a");
        });
        pause(20);
        shot("recipes", () -> new RecipeScreen(null, Items.CHEST, false));
        for (MacroWorkbenchScreen.Tab tab : List.of(MacroWorkbenchScreen.Tab.CANVAS, MacroWorkbenchScreen.Tab.KEYBOARD,
                MacroWorkbenchScreen.Tab.MACROS, MacroWorkbenchScreen.Tab.SCRIPTS,
                MacroWorkbenchScreen.Tab.CONFIGURATION)) {
            shot(tab.name().toLowerCase(java.util.Locale.ROOT), () -> new MacroWorkbenchScreen(null, tab));
        }
        shot("worldmap", () -> new WorldMapScreen(null));
        run("~guide shots done", () -> {
            setScreen(null);
            MacroDataHandler.removeMacro("guide_home");
            MacroDataHandler.removeMacro("guide_day");
            for (int i = 0; i < noisy.size(); i++) {
                noisy.get(i).setEnabled(wasOn.get(i));
            }
        });
    }

    private static void shot(String name, Supplier<Screen> screen) {
        run("~open " + name, () -> setScreen(screen.get()));
        settle(name);
    }

    /** Waits for the screen to finish loading, clears chat and pop-ups, then takes the picture. */
    private static void settle(String name) {
        pause(40);
        run("~tidy " + name, () -> {
            // The corner, so no row is hovered and no tooltip is in the picture.
            SDLMouse.SDL_WarpMouseInWindow(mc().getWindow().handle(), 2, 2);
            mc().gui.hud.getChat().clearMessages(false);
            mc().gui.toastManager().clear();
        });
        pause(3);
        run("~shot " + name, () -> screenshot("guide-" + name));
        pause(3);
    }
}
