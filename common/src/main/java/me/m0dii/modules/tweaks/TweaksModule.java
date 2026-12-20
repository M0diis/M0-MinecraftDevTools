package me.m0dii.modules.tweaks;

import me.m0dii.platform.event.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import me.m0dii.modules.Module;
import me.m0dii.utils.ModConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public class TweaksModule extends Module {

    public static final TweaksModule INSTANCE = new TweaksModule();

    /** One on/off row of the ClickGUI list. */
    private record Tweak(String label, BooleanSupplier value, Runnable toggle) {
    }

    /** Every tweak, in the order the ClickGUI lists them. */
    private static final List<Tweak> TWEAKS = List.of(
            new Tweak("Hide Own Effect Particles", () -> ModConfig.tweaksHideOwnEffectParticles,
                    () -> ModConfig.tweaksHideOwnEffectParticles = !ModConfig.tweaksHideOwnEffectParticles),
            new Tweak("Hide Offhand Item", () -> ModConfig.tweaksHideOffhandItem,
                    () -> ModConfig.tweaksHideOffhandItem = !ModConfig.tweaksHideOffhandItem),
            new Tweak("Disable Block Breaking Particles", () -> ModConfig.tweaksDisableBlockBreakingParticles,
                    () -> ModConfig.tweaksDisableBlockBreakingParticles = !ModConfig.tweaksDisableBlockBreakingParticles),
            new Tweak("Disable All Particles", () -> ModConfig.tweaksDisableParticles,
                    () -> ModConfig.tweaksDisableParticles = !ModConfig.tweaksDisableParticles),
            new Tweak("Disable Entity Rendering", () -> ModConfig.tweaksDisableEntityRendering,
                    () -> ModConfig.tweaksDisableEntityRendering = !ModConfig.tweaksDisableEntityRendering),
            new Tweak("Disable Block Entity Rendering", () -> ModConfig.tweaksDisableBlockEntityRendering,
                    () -> ModConfig.tweaksDisableBlockEntityRendering = !ModConfig.tweaksDisableBlockEntityRendering),
            new Tweak("Disable Dead Mob Rendering", () -> ModConfig.tweaksDisableDeadMobRendering,
                    () -> ModConfig.tweaksDisableDeadMobRendering = !ModConfig.tweaksDisableDeadMobRendering),
            new Tweak("Disable Armor Stand Rendering", () -> ModConfig.tweaksDisableArmorStandRendering,
                    () -> ModConfig.tweaksDisableArmorStandRendering = !ModConfig.tweaksDisableArmorStandRendering),
            new Tweak("Disable Falling Block Rendering", () -> ModConfig.tweaksDisableFallingBlockRendering,
                    () -> ModConfig.tweaksDisableFallingBlockRendering = !ModConfig.tweaksDisableFallingBlockRendering),
            new Tweak("Disable Beacon Beams", () -> ModConfig.tweaksDisableBeaconBeams,
                    () -> ModConfig.tweaksDisableBeaconBeams = !ModConfig.tweaksDisableBeaconBeams),
            new Tweak("Disable Nether Fog", () -> ModConfig.tweaksDisableNetherFog,
                    () -> ModConfig.tweaksDisableNetherFog = !ModConfig.tweaksDisableNetherFog),
            new Tweak("Disable Render Distance Fog", () -> ModConfig.tweaksDisableRenderDistanceFog,
                    () -> ModConfig.tweaksDisableRenderDistanceFog = !ModConfig.tweaksDisableRenderDistanceFog),
            new Tweak("Disable Rain Effects", () -> ModConfig.tweaksDisableRainEffects,
                    () -> ModConfig.tweaksDisableRainEffects = !ModConfig.tweaksDisableRainEffects),
            new Tweak("Disable Fire Overlay", () -> ModConfig.tweaksDisableFireOverlay,
                    () -> ModConfig.tweaksDisableFireOverlay = !ModConfig.tweaksDisableFireOverlay),
            new Tweak("Disable Underwater Overlay", () -> ModConfig.tweaksDisableWaterOverlay,
                    () -> ModConfig.tweaksDisableWaterOverlay = !ModConfig.tweaksDisableWaterOverlay),
            new Tweak("Disable Freeze Overlay", () -> ModConfig.tweaksDisableFreezeOverlay,
                    () -> ModConfig.tweaksDisableFreezeOverlay = !ModConfig.tweaksDisableFreezeOverlay),
            new Tweak("Disable Nausea", () -> ModConfig.tweaksDisableNausea,
                    () -> ModConfig.tweaksDisableNausea = !ModConfig.tweaksDisableNausea),
            new Tweak("Keep Screens In Portals", () -> ModConfig.tweaksDisablePortalScreenClosing,
                    () -> ModConfig.tweaksDisablePortalScreenClosing = !ModConfig.tweaksDisablePortalScreenClosing),
            new Tweak("Disable Portal Sound", () -> ModConfig.tweaksDisablePortalSound,
                    () -> ModConfig.tweaksDisablePortalSound = !ModConfig.tweaksDisablePortalSound),
            new Tweak("Disable Sounds", () -> ModConfig.tweaksDisableSounds,
                    () -> ModConfig.tweaksDisableSounds = !ModConfig.tweaksDisableSounds),
            new Tweak("Disable Hurt Camera", () -> ModConfig.tweaksDisableHurtCamera,
                    () -> ModConfig.tweaksDisableHurtCamera = !ModConfig.tweaksDisableHurtCamera),
            new Tweak("Disable View Bobbing", () -> ModConfig.tweaksDisableViewBobbing,
                    () -> ModConfig.tweaksDisableViewBobbing = !ModConfig.tweaksDisableViewBobbing),
            new Tweak("Disable Wall Unsprint", () -> ModConfig.tweaksDisableWallUnsprint,
                    () -> ModConfig.tweaksDisableWallUnsprint = !ModConfig.tweaksDisableWallUnsprint),
            new Tweak("Angel Block", () -> ModConfig.tweaksAngelBlock,
                    () -> ModConfig.tweaksAngelBlock = !ModConfig.tweaksAngelBlock),
            new Tweak("Permanent Sneak", () -> ModConfig.tweaksPermanentSneak,
                    () -> ModConfig.tweaksPermanentSneak = !ModConfig.tweaksPermanentSneak),
            new Tweak("Permanent Sprint", () -> ModConfig.tweaksPermanentSprint,
                    () -> ModConfig.tweaksPermanentSprint = !ModConfig.tweaksPermanentSprint),
            // Works on its own, also while the Tweaks module is off; it has its own module under Movement.
            new Tweak("Creative No-Clip", CreativeNoClipModule.INSTANCE::isEnabled,
                    CreativeNoClipModule.INSTANCE::toggleEnabled),
            new Tweak("Low Fire", () -> ModConfig.tweaksLowFire,
                    () -> ModConfig.tweaksLowFire = !ModConfig.tweaksLowFire),
            new Tweak("Low Shield", () -> ModConfig.tweaksLowShield,
                    () -> ModConfig.tweaksLowShield = !ModConfig.tweaksLowShield),
            new Tweak("Safe Walk", () -> ModConfig.tweaksSafeWalk,
                    () -> ModConfig.tweaksSafeWalk = !ModConfig.tweaksSafeWalk),
            new Tweak("Instant Respawn", () -> ModConfig.tweaksInstantRespawn,
                    () -> ModConfig.tweaksInstantRespawn = !ModConfig.tweaksInstantRespawn));

    private TweaksModule() {
        super("tweaks", "Tweaks", ModConfig.tweaksModuleEnabled);
    }

    @Override
    public void register() {
        ClientTickEvents.END_CLIENT_TICK.register(this::respawnAtOnce);
    }

    @Override
    public void setEnabled(boolean enabled) {
        if (this.enabled == enabled) {
            return;
        }

        super.setEnabled(enabled);
        ModConfig.updateAndSave(() -> ModConfig.tweaksModuleEnabled = this.enabled);
    }

    public boolean hideOwnEffectParticles() {
        return isEnabled() && ModConfig.tweaksHideOwnEffectParticles;
    }

    public boolean hideOffhandItem() {
        return isEnabled() && ModConfig.tweaksHideOffhandItem;
    }

    public boolean disableBlockBreakingParticles() {
        return isEnabled() && ModConfig.tweaksDisableBlockBreakingParticles;
    }

    public boolean disableEntityRendering() {
        return isEnabled() && ModConfig.tweaksDisableEntityRendering;
    }

    public boolean disableNetherFog() {
        return isEnabled() && ModConfig.tweaksDisableNetherFog;
    }

    public boolean disableRainEffects() {
        return isEnabled() && ModConfig.tweaksDisableRainEffects;
    }

    public boolean disableSounds() {
        return isEnabled() && ModConfig.tweaksDisableSounds;
    }

    public boolean disableWallUnsprint() {
        return isEnabled() && ModConfig.tweaksDisableWallUnsprint;
    }

    public boolean angelBlock() {
        return isEnabled() && ModConfig.tweaksAngelBlock;
    }

    public boolean permanentSneak() {
        return isEnabled() && ModConfig.tweaksPermanentSneak;
    }

    public boolean permanentSprint() {
        return isEnabled() && ModConfig.tweaksPermanentSprint;
    }

    public boolean disableHurtCamera() {
        return isEnabled() && ModConfig.tweaksDisableHurtCamera;
    }

    public boolean disableViewBobbing() {
        return isEnabled() && ModConfig.tweaksDisableViewBobbing;
    }

    public boolean disableRenderDistanceFog() {
        return isEnabled() && ModConfig.tweaksDisableRenderDistanceFog;
    }

    public boolean lowFire() {
        return isEnabled() && ModConfig.tweaksLowFire;
    }

    public boolean lowShield() {
        return isEnabled() && ModConfig.tweaksLowShield;
    }

    public boolean safeWalk() {
        return isEnabled() && ModConfig.tweaksSafeWalk;
    }

    /** Skips the death screen. Not in hardcore, where respawning turns you into a spectator. */
    private void respawnAtOnce(Minecraft client) {
        if (isEnabled() && ModConfig.tweaksInstantRespawn && client.player != null && client.level != null
                && client.gui.screen() instanceof DeathScreen && !client.level.getLevelData().isHardcore()) {
            client.player.respawn();
            client.gui.setScreen(null);
        }
    }

    public boolean disableFireOverlay() {
        return isEnabled() && ModConfig.tweaksDisableFireOverlay;
    }

    public boolean disableWaterOverlay() {
        return isEnabled() && ModConfig.tweaksDisableWaterOverlay;
    }

    public boolean disableFreezeOverlay() {
        return isEnabled() && ModConfig.tweaksDisableFreezeOverlay;
    }

    public boolean disableNausea() {
        return isEnabled() && ModConfig.tweaksDisableNausea;
    }

    public boolean disablePortalScreenClosing() {
        return isEnabled() && ModConfig.tweaksDisablePortalScreenClosing;
    }

    public boolean disablePortalSound() {
        return isEnabled() && ModConfig.tweaksDisablePortalSound;
    }

    public boolean disableParticles() {
        return isEnabled() && ModConfig.tweaksDisableParticles;
    }

    public boolean disableBlockEntityRendering() {
        return isEnabled() && ModConfig.tweaksDisableBlockEntityRendering;
    }

    public boolean disableBeaconBeams() {
        return isEnabled() && ModConfig.tweaksDisableBeaconBeams;
    }

    public boolean disableDeadMobRendering() {
        return isEnabled() && ModConfig.tweaksDisableDeadMobRendering;
    }

    public boolean disableArmorStandRendering() {
        return isEnabled() && ModConfig.tweaksDisableArmorStandRendering;
    }

    public boolean disableFallingBlockRendering() {
        return isEnabled() && ModConfig.tweaksDisableFallingBlockRendering;
    }

    @Override
    public List<String> getSettingsDisplay() {
        List<String> settings = new ArrayList<>();
        settings.add("Toggle: " + onOff(isEnabled()));
        for (Tweak tweak : TWEAKS) {
            settings.add(tweak.label() + ": " + onOff(tweak.value().getAsBoolean()));
        }
        return settings;
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        if (settingIndex == 0) {
            toggleEnabled();
        } else if (settingIndex > 0 && settingIndex <= TWEAKS.size()) {
            ModConfig.updateAndSave(TWEAKS.get(settingIndex - 1).toggle());
        }
    }

    private String onOff(boolean value) {
        return value ? "ON" : "OFF";
    }
}
