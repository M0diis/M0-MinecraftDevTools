package me.m0dii.modules.nbthud;

import com.mojang.blaze3d.platform.InputConstants;
import lombok.Getter;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.Module;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import net.minecraft.resources.Identifier;

public class NBTInfoHudModule extends Module {

    public static final NBTInfoHudModule INSTANCE = new NBTInfoHudModule();

    @Getter
    private final NBTInfoHudRenderer renderer = new NBTInfoHudRenderer();

    private NBTInfoHudModule() {
        super("nbt_info_hud_overlay", "NBT Info HUD", false);
    }

    @Override
    public void register() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "nbt_info_hud"),
                (ctx, tick) -> me.m0dii.layout.ClientViewport.wholeWindow(ctx, () -> me.m0dii.modules.hudcanvas.HudDim.run(
                        me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR,
                        me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas, () -> renderer.onHudRender(ctx, tick)))
        );

        registerPressedKeybind(KeybindCatalog.BLOCK_INSPECTOR_TOGGLE.translationKey(),
                InputConstants.Type.KEYBOARD,
                KeybindCatalog.BLOCK_INSPECTOR_TOGGLE.defaultKey(),
                client -> toggleEnabled());
    }

    @Override
    protected void onUserEnabled() {
        me.m0dii.modules.hudcanvas.HudCanvasDataHandler.place(
                me.m0dii.modules.hudcanvas.HudCanvasDataHandler.ELEMENT_NBT_INSPECTOR, me.m0dii.modules.macros.gui.MacroWorkbenchExternalProxies::defaultNbtInspectorCanvas);
    }

    @Override
    public void onEnable() {
        renderer.setEnabled(true);
    }

    @Override
    public void onDisable() {
        renderer.setEnabled(false);
    }


}
