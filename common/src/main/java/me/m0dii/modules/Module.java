package me.m0dii.modules;

import net.minecraft.client.gui.screens.Screen;
import java.util.function.UnaryOperator;
import com.mojang.blaze3d.platform.InputConstants;
import lombok.Getter;
import me.m0dii.utils.KeybindManager;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import me.m0dii.modules.state.ModuleStateStore;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Base class with common module utilities.
 */
public abstract class Module extends ModuleBase {
    private static final String SERVER_SIDE_OPT_IN_DEBUG_BYPASS_PROPERTY = "m0dev.debug.bypassServerSideOptIn";

    @Getter
    private final Minecraft client = Minecraft.getInstance();

    public ClientLevel getWorld() {
        return client.level;
    }

    @Getter
    protected final LocalPlayer player = client.player;

    @Getter
    protected KeyMapping keyBinding;

    /** Every key this module listens to, for the module browser to show and rebind. */
    @Getter
    private final List<KeyMapping> keyMappings = new ArrayList<>();

    protected Module(@NotNull String id, @NotNull String displayName, boolean defaultEnabled) {
        super(id, displayName, defaultEnabled);
    }

    protected boolean isClientNull() {
        return getClient() == null || getClient().player == null || getClient().level == null;
    }

    public boolean requiresServerSideOptIn() {
        return false;
    }

    protected @Nullable Identifier getRequiredServerOptInChannel() {
        return null;
    }

    public boolean hasRequiredServerSideOptIn() {
        if (!requiresServerSideOptIn()) {
            return true;
        }

        if (isServerSideOptInDebugBypassEnabled()) {
            return true;
        }

        Minecraft mc = getClient();
        if (mc == null) {
            return false;
        }

        // Singleplayer worlds are local, so no server handshake is required.
        if (mc.isLocalServer()) {
            return true;
        }

        Identifier channel = getRequiredServerOptInChannel();
        return channel != null && ClientPlayNetworking.canSend(channel);
    }

    protected boolean isServerSideOptInDebugBypassEnabled() {
        return Boolean.getBoolean(SERVER_SIDE_OPT_IN_DEBUG_BYPASS_PROPERTY);
    }

    protected String getServerSideOptInStatus() {
        if (isServerSideOptInDebugBypassEnabled()) {
            return "DEBUG BYPASS";
        }
        return hasRequiredServerSideOptIn() ? "OK" : "MISSING";
    }

    protected void notifyMissingServerSideOptIn() {
        if (getClient().player != null) {
            getClient().player.sendOverlayMessage(
                    Component.literal(displayName + " requires server-side opt-in and is disabled on this server."));
        }
    }

    @Override
    protected boolean canEnable() {
        return hasRequiredServerSideOptIn();
    }

    @Override
    protected void onEnableRefused() {
        notifyMissingServerSideOptIn();
    }

    @Override
    protected void showStatus(String message) {
        if (getClient().player != null) {
            getClient().player.sendOverlayMessage(Component.literal(message));
        }
    }

    @Override
    protected String keyLabel() {
        return keyName(keyBinding);
    }

    @Override
    protected void onToggled() {
        ModuleStateStore.onModuleToggled(this);
    }

    /**
     * Register a keybind that will call the provided action (Consumer<MinecraftClient>) when pressed.
     */
    protected KeyMapping registerPressedKeybind(@NotNull String translationKey,
                                                @NotNull InputConstants.Type type,
                                                int defaultKey,
                                                @NotNull Consumer<@NotNull Minecraft> action) {
        KeyMapping kb = KeybindManager.registerPressedKeybind(translationKey, type, defaultKey, action);
        this.keyBinding = kb;
        return trackKeybind(kb);
    }

    /**
     * Register a held keybind that will call the provided heldAction when pressed and releasedAction when released.
     */
    protected KeyMapping registerHeldKeybind(@NotNull String translationKey,
                                             @NotNull InputConstants.Type type,
                                             int defaultKey,
                                             @NotNull Consumer<@NotNull Minecraft> heldAction,
                                             @NotNull Consumer<@NotNull Minecraft> releasedAction) {
        KeyMapping kb = KeybindManager.registerHeldKeybind(translationKey, type, defaultKey, heldAction, releasedAction);
        this.keyBinding = kb;
        return trackKeybind(kb);
    }

    /** Lists a key registered directly with {@link KeybindManager} among this module's keys. */
    protected KeyMapping trackKeybind(KeyMapping key) {
        keyMappings.add(key);
        return key;
    }

    /**
     * The module's own screen, made for the screen it should return to; the module browser shows an "Open" button for
     * it. Null when the module has none.
     */
    public @Nullable UnaryOperator<Screen> screen() {
        return null;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = super.getSettingsDisplay();
        if (requiresServerSideOptIn()) {
            settings.add("Server Opt-In: " + getServerSideOptInStatus());
        }
        return settings;
    }

    /** The key as the player knows it ("Right Shift", "'"), not its internal id ("key.keyboard.apostrophe"). */
    protected static String keyName(KeyMapping key) {
        return key == null || key.isUnbound() ? "None" : key.getTranslatedKeyMessage().getString();
    }
}
