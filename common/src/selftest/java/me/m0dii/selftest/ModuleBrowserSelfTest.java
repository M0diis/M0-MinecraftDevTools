package me.m0dii.selftest;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.modules.autotool.AutoToolModule;
import me.m0dii.modules.containersearch.ContainerSearchModule;
import me.m0dii.modules.clickgui.ModuleBrowserScreen;
import me.m0dii.modules.fullbright.FullbrightModule;
import me.m0dii.modules.zoom.ZoomModule;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;

import static me.m0dii.selftest.SelfTest.invoke;
import static me.m0dii.selftest.SelfTest.mc;
import static me.m0dii.selftest.SelfTest.pause;
import static me.m0dii.selftest.SelfTest.require;
import static me.m0dii.selftest.SelfTest.run;
import static me.m0dii.selftest.SelfTest.screenshot;
import static me.m0dii.selftest.SelfTest.server;
import static me.m0dii.selftest.SelfTest.setScreen;

/** The module browser at several GUI scales, rebinding a key through it and the pause menu button. */
final class ModuleBrowserSelfTest {
    private static int originalScale;

    private ModuleBrowserSelfTest() {
    }

    static void plan() {
        run("~browser scale", () -> originalScale = mc().options.guiScale().get());
        for (int scale = 1; scale <= 4; scale++) {
            int wanted = scale;
            run("~scale " + wanted, () -> {
                mc().options.guiScale().set(wanted);
                mc().resizeGui();
                setScreen(new ModuleBrowserScreen(null, ZoomModule.INSTANCE));
            });
            pause(5);
            run("~browser shot " + wanted, () -> screenshot("browser-scale" + wanted));
        }
        run("~search", () -> {
            for (char c : "light".toCharArray()) {
                mc().gui.screen().charTyped(new net.minecraft.client.input.CharacterEvent(c));
            }
        });
        pause(5);
        run("~search shot", () -> screenshot("browser-search"));
        run("escape clears the search before closing", () -> {
            press(InputConstants.KEY_ESCAPE);
            require(mc().gui.screen() instanceof ModuleBrowserScreen, "the browser closed");
        });
        run("~narrow detail", () -> {
            setScreen(new ModuleBrowserScreen(null, FullbrightModule.INSTANCE));
            press(InputConstants.KEY_RIGHT);
        });
        pause(5);
        run("~detail shot", () -> screenshot("browser-detail"));
        run("~wide again", () -> {
            mc().options.guiScale().set(1);
            mc().resizeGui();
            setScreen(new ModuleBrowserScreen(null, ZoomModule.INSTANCE));
        });
        pause(5);
        run("a key is bound and reset in the browser", () -> {
            Screen screen = mc().gui.screen();
            Module zoom = ZoomModule.INSTANCE;
            int top = (int) invoke(screen, "settingsTop", zoom);
            double x = (int) invoke(screen, "settingsRight") - 12;
            double y = top + 9;
            String before = zoom.getKeyBinding().saveString();
            click(screen, x, y, InputConstants.MOUSE_BUTTON_LEFT);
            press(InputConstants.KEY_J);
            require(zoom.getKeyBinding().saveString().equals("key.keyboard.j"),
                    "bound " + zoom.getKeyBinding().saveString() + ", was " + before);
            click(screen, x, y, InputConstants.MOUSE_BUTTON_RIGHT);
            require(zoom.getKeyBinding().isDefault(), "not reset: " + zoom.getKeyBinding().saveString());
        });
        run("~keybind shot", () -> screenshot("browser-keybind"));
        run("~restore scale", () -> {
            mc().options.guiScale().set(originalScale);
            mc().resizeGui();
        });
        run("the pause menu has the modules button", () -> {
            setScreen(new PauseScreen(true));
            require(mc().gui.screen().children().stream().anyMatch(child ->
                    child instanceof net.minecraft.client.gui.components.Button button
                            && button.getMessage().getString().equals("M0 Tools")), "no button");
        });
        pause(5);
        run("~pause shot", () -> screenshot("pause-menu"));
        run("~close", () -> setScreen(null));
        pause(5);
        containerSearch();
        autoTool();
    }

    private static void containerSearch() {
        run("~stock the inventory", () -> {
            server("item replace entity @a hotbar.0 with minecraft:dirt");
            server("item replace entity @a hotbar.1 with minecraft:diamond_pickaxe");
            server("item replace entity @a hotbar.2 with minecraft:shulker_box[container=[{slot:0,item:{id:'minecraft:diamond'}}]]");
            server("gamemode survival @a");
        });
        pause(20);
        run("~open inventory", () -> setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc().player)));
        pause(5);
        run("Ctrl+F opens the container search", () -> {
            mc().gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_F, InputConstants.KEY_F,
                    InputConstants.MOD_CONTROL));
            require(mc().gui.screen().getFocused() instanceof net.minecraft.client.gui.components.EditBox, "no box");
            for (char c : "diamond".toCharArray()) {
                mc().gui.screen().charTyped(new net.minecraft.client.input.CharacterEvent(c));
            }
            // Keycode 'e', as SDL sends it; the scancode alone would read as Backspace.
            mc().gui.screen().keyPressed(new KeyEvent(InputConstants.KEY_E, 'e', 0));
            require(mc().gui.screen() != null, "the inventory key closed the screen while typing");
        });
        pause(5);
        run("~search shot", () -> screenshot("container-search"));
        run("a shulker box matches what it holds", () -> {
            var inventory = mc().player.getInventory();
            require(ContainerSearchModule.matches(inventory.getItem(2), "diamond"), "shulker");
            require(!ContainerSearchModule.matches(inventory.getItem(0), "diamond"), "dirt");
        });
        run("~close", () -> setScreen(null));
    }

    private static void autoTool() {
        run("~mine stone", () -> {
            server("execute at @a run fill ~-1 ~ ~1 ~1 ~2 ~1 minecraft:stone");
            server("execute as @a at @s run tp @s ~ ~ ~ 0 0");
            AutoToolModule.INSTANCE.setEnabled(true);
            mc().player.getInventory().setSelectedSlot(0);
        });
        pause(20);
        run("~hold attack", () -> mc().options.keyAttack.setDown(true));
        pause(3);
        run("auto tool picks the pickaxe", () -> require(mc().player.getInventory().getSelectedSlot() == 1,
                "slot " + mc().player.getInventory().getSelectedSlot()));
        run("~release", () -> mc().options.keyAttack.setDown(false));
        pause(3);
        run("auto tool switches back", () -> require(mc().player.getInventory().getSelectedSlot() == 0,
                "slot " + mc().player.getInventory().getSelectedSlot()));
        run("~reset", () -> {
            AutoToolModule.INSTANCE.setEnabled(false);
            server("gamemode creative @a");
        });
        pause(5);
    }

    private static void press(int key) {
        mc().gui.screen().keyPressed(new KeyEvent(key, key, 0));
    }

    private static void click(Screen screen, double x, double y, int button) {
        screen.mouseClicked(new MouseButtonEvent(x, y, new MouseButtonInfo(button, 0)), false);
    }
}
