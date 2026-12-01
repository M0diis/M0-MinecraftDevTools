package me.m0dii.modules.tweaks;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.modules.Module;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

/**
 * Flying through blocks in creative mode. The setting is the single source of truth, so this module, the Tweaks list
 * and the Settings page always agree. Also keeps the server informed about whether the player wants it.
 */
public final class CreativeNoClipModule extends Module {

    public static final CreativeNoClipModule INSTANCE = new CreativeNoClipModule();

    private ClientPacketListener toldConnection;
    private boolean told;

    private CreativeNoClipModule() {
        super("creative_noclip", "Creative No-Clip", ModConfig.tweaksCreativeNoClip);
    }

    @Override
    public boolean isEnabled() {
        return ModConfig.tweaksCreativeNoClip;
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (isEnabled() == enabled) {
            return;
        }
        if (enabled && !hasRequiredServerSideOptIn()) {
            notifyMissingServerSideOptIn();
            return;
        }
        ModConfig.updateAndSave(() -> ModConfig.tweaksCreativeNoClip = enabled);
    }

    @Override
    public boolean requiresServerSideOptIn() {
        return true;
    }

    @Override
    protected @Nullable Identifier getRequiredServerOptInChannel() {
        return CreativeNoClip.NoClipPayload.ID.id();
    }

    @Override
    public void register() {
        registerPressedKeybind(KeybindCatalog.NOCLIP_TOGGLE.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.NOCLIP_TOGGLE.defaultKey(), client -> toggleEnabled());
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft client) {
        ClientPacketListener connection = client.getConnection();
        if (connection != toldConnection) {
            toldConnection = connection;
            told = false;
        }
        boolean supported = connection != null && ClientPlayNetworking.canSend(CreativeNoClip.NoClipPayload.ID);
        boolean wanted = supported && client.player != null && isEnabled();
        if (wanted != told && supported) {
            ClientPlayNetworking.send(new CreativeNoClip.NoClipPayload(wanted));
            told = wanted;
        }
        CreativeNoClip.setClientRequested(wanted);
    }
}
