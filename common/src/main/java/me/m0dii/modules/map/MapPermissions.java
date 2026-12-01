package me.m0dii.modules.map;

import me.m0dii.modules.optin.RestrictedModuleOptInNetworking;
import me.m0dii.modules.xray.network.XrayOptInNetworking;
import me.m0dii.platform.network.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * What the maps may reveal. Terrain seen from above is always allowed; mobs and players on the map follow the
 * Entity Radar opt-in, and cave mode (which shows what is underground) follows the X-Ray opt-in.
 */
public final class MapPermissions {
    private MapPermissions() {
    }

    public static boolean entities() {
        return allowed(RestrictedModuleOptInNetworking.ENTITY_RADAR_CHANNEL_ID);
    }

    public static boolean caves() {
        return allowed(XrayOptInNetworking.CHANNEL_ID);
    }

    private static boolean allowed(Identifier channel) {
        return Minecraft.getInstance().isLocalServer()
                || Boolean.getBoolean("m0dev.debug.bypassServerSideOptIn")
                || ClientPlayNetworking.canSend(channel);
    }
}
