package me.m0dii.modules.fastquit;

import com.mojang.blaze3d.systems.RenderSystem;
import me.m0dii.M0DevTools;
import me.m0dii.mixin.fastquit.MinecraftSdlAccessor;
import me.m0dii.mixin.fastquit.MinecraftServerStorageAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Keeps track of the worlds that are saving after you left them, and waits for them when it must. */
public final class FastQuitManager {
    /** Servers that were left and have not finished saving, with the moment you left. */
    private static final Map<IntegratedServer, Long> SAVING = Collections.synchronizedMap(new HashMap<>());

    private FastQuitManager() {
    }

    private static final Map<IntegratedServer, SavingToast> TOASTS = Collections.synchronizedMap(new HashMap<>());

    private static int totalLeft;

    /** How many worlds were left while still saving, since the game started. */
    public static int totalLeft() {
        return totalLeft;
    }

    public static boolean active() {
        return FastQuitModule.INSTANCE.isEnabled();
    }

    /** Called when the client lets go of a server that is still shutting down. */
    public static void leave(IntegratedServer server) {
        SAVING.put(server, System.nanoTime());
        totalLeft++;
        if (FastQuitModule.INSTANCE.isLowPriority()) {
            server.getRunningThread().setPriority(Thread.MIN_PRIORITY + 1);
        }
        M0DevTools.LOGGER.info("[FastQuit] Left \"{}\"; it keeps saving in the background.", name(server));
        if (FastQuitModule.INSTANCE.isToasts()) {
            SavingToast toast = new SavingToast(server, name(server));
            TOASTS.put(server, toast);
            Minecraft client = Minecraft.getInstance();
            client.execute(() -> client.gui.toastManager().addToast(toast));
        }
    }

    /** Called by the server thread when it is completely done. */
    public static void finished(IntegratedServer server) {
        Long since = SAVING.remove(server);
        if (since == null) {
            return;
        }
        double seconds = (System.nanoTime() - since) / 1.0E9;
        String text = String.format(Locale.ROOT, "\"%s\" saved (%.1fs)", name(server), seconds);
        M0DevTools.LOGGER.info("[FastQuit] {}", text);
        SavingToast toast = TOASTS.remove(server);
        if (toast != null) {
            toast.finish(seconds);
        }
    }

    public static boolean anySaving() {
        return !SAVING.isEmpty();
    }

    private static String name(IntegratedServer server) {
        return server.getWorldData().getLevelName();
    }

    private static Path directory(IntegratedServer server) {
        LevelStorageSource.LevelStorageAccess access = ((MinecraftServerStorageAccessor) server).m0dev$storageSource();
        return access.getLevelDirectory().path();
    }

    /** The server still saving the world in this folder, if any. */
    public static Optional<IntegratedServer> saving(Path levelDirectory) {
        synchronized (SAVING) {
            for (IntegratedServer server : SAVING.keySet()) {
                try {
                    if (directory(server).equals(levelDirectory)) {
                        return Optional.of(server);
                    }
                } catch (RuntimeException ignored) {
                    // a half-closed server: it is not the one
                }
            }
        }
        return Optional.empty();
    }

    /** Waits for the world with this id (folder name) if it is saving, and for every save when only one may run. */
    public static void waitBeforeOpening(LevelStorageSource source, String levelId) {
        if (SAVING.isEmpty()) {
            return;
        }
        List<IntegratedServer> wait = new ArrayList<>();
        saving(source.getBaseDir().resolve(levelId)).ifPresent(wait::add);
        if (!FastQuitModule.INSTANCE.isAllowMultiple()) {
            synchronized (SAVING) {
                for (IntegratedServer server : SAVING.keySet()) {
                    if (!wait.contains(server)) {
                        wait.add(server);
                    }
                }
            }
        }
        waitFor(wait);
    }

    /** Waits for all saves, as the game closes. */
    public static void exit() {
        try {
            waitFor(new ArrayList<>(SAVING.keySet()));
        } catch (RuntimeException e) {
            M0DevTools.LOGGER.warn("[FastQuit] Could not wait for the saves", e);
            for (IntegratedServer server : new ArrayList<>(SAVING.keySet())) {
                try {
                    server.getRunningThread().join();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    /** Blocks the client, drawing a message and keeping the window alive, until the servers are done. */
    public static void waitFor(Collection<IntegratedServer> servers) {
        if (servers.isEmpty()) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        if (!client.isSameThread()) {
            for (IntegratedServer server : servers) {
                if (Thread.currentThread() == server.getRunningThread()) {
                    return; // would wait for itself
                }
            }
            client.submit(() -> waitFor(servers)).join();
            return;
        }
        Screen before = client.gui.screen();
        StringBuilder names = new StringBuilder();
        for (IntegratedServer server : servers) {
            names.append(names.isEmpty() ? "" : "\" & \"").append(name(server));
        }
        M0DevTools.LOGGER.info("[FastQuit] Waiting for \"{}\" to finish saving.", names);
        for (IntegratedServer server : servers) {
            server.getRunningThread().setPriority(Thread.NORM_PRIORITY);
        }
        try {
            client.gui.setScreen(new GenericMessageScreen(Component.literal("Still saving \"" + names + "\"...")));
            while (servers.stream().anyMatch(server -> !server.isShutdown())) {
                RenderSystem.pumpEvents(((MinecraftSdlAccessor) client).m0dev$sdlEventHandler());
                client.renderFrame(false);
            }
        } finally {
            client.setScreenAndShow(before);
        }
    }
}
