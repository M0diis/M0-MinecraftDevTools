package me.m0dii.modules.profiler;

import com.mojang.blaze3d.platform.InputConstants;
import me.m0dii.M0DevToolsClient;
import me.m0dii.modules.macros.gui.MacroWorkbenchScreen;
import me.m0dii.modules.Module;
import me.m0dii.platform.client.HudElementRegistry;
import me.m0dii.platform.client.VanillaHudElements;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.event.ClientTickEvents;
import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Live profiler overlay with per-entity lag attribution. The server's numbers (who ticks slowly, in which chunk) come
 * from {@link ProfilerServer} and need the mod there and operator rights; singleplayer always has both. Without them
 * the overlay shows what the client itself spends ticking the entities and block entities it knows about.
 */
public final class ProfilerModule extends Module {
    public static final ProfilerModule INSTANCE = new ProfilerModule();

    private static final long STALE_MS = 3000;
    private static final int REFRESH_TICKS = TickProfiler.BUCKET_TICKS;
    private static final int OVERLAY_ROWS = 5;

    /** Whose ticking is shown. */
    public enum Source {
        SERVER, CLIENT;

        public Source other() {
            return this == SERVER ? CLIENT : SERVER;
        }

        public String label() {
            return name().charAt(0) + name().substring(1).toLowerCase(Locale.ROOT);
        }
    }

    private Source source = Source.SERVER;
    private boolean overlayVisible = true;
    private TickProfiler.Report serverReport = TickProfiler.Report.EMPTY;
    private TickProfiler.Report clientReport = TickProfiler.Report.EMPTY;
    private long serverReportAt;
    private boolean subscribed;
    private int ticks;
    private @Nullable ClientPacketListener connection;

    private ProfilerModule() {
        super("profiler", "Profiler", false);
    }

    @Override
    public void register() {
        ClientPlayNetworking.registerGlobalReceiver(ProfilerPayloads.ReportPayload.ID, (payload, context) ->
                context.client().execute(() -> {
                    serverReport = payload.report();
                    serverReportAt = System.currentTimeMillis();
                }));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
                Identifier.fromNamespaceAndPath(M0DevToolsClient.MOD_ID, "profiler_hud"), this::renderOverlay);
        registerPressedKeybind(KeybindCatalog.PROFILER_SCREEN.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.PROFILER_SCREEN.defaultKey(),
                client -> openPanel());
        registerCommands();
    }

    @Override
    protected void onDisable() {
        syncFeeds(Minecraft.getInstance());
    }

    @Override
    protected void onEnable() {
        ticks = REFRESH_TICKS;
        syncFeeds(Minecraft.getInstance());
    }

    // ---- state read by the screen and overlay ----

    public Source source() {
        return source;
    }

    public void setSource(Source source) {
        this.source = source;
        ticks = REFRESH_TICKS;
        syncFeeds(Minecraft.getInstance());
    }

    public boolean overlayVisible() {
        return overlayVisible;
    }

    public void setOverlayVisible(boolean visible) {
        this.overlayVisible = visible;
    }

    /** Whether the server can be profiled from here: the mod must be on it. Operator rights are checked by it. */
    public boolean serverSupported() {
        Minecraft client = Minecraft.getInstance();
        return client.getConnection() != null && ClientPlayNetworking.canSend(ProfilerPayloads.SubscribePayload.ID);
    }

    /** The source actually shown: the client's when the server cannot be asked. */
    public Source effectiveSource() {
        return source == Source.SERVER && !serverSupported() ? Source.CLIENT : source;
    }

    public TickProfiler.Report report() {
        return effectiveSource() == Source.SERVER ? serverReport : clientReport;
    }

    /** Whether the server's report is arriving; false while waiting for the first one or without permission. */
    public boolean serverReportFresh() {
        return System.currentTimeMillis() - serverReportAt < STALE_MS;
    }

    /** What the overlay and screen say about where the numbers come from and how fresh they are. */
    public String statusLine() {
        if (source == Source.SERVER && !serverSupported()) {
            return "Client only: the server does not have the mod.";
        }
        if (effectiveSource() == Source.SERVER && !serverReportFresh()) {
            return "Waiting for the server (operator rights are needed).";
        }
        return effectiveSource().label() + " ticking, averaged over " + ProfilerHooks.WINDOW_BUCKETS + " s";
    }

    private boolean wanted() {
        return isEnabled();
    }

    private void tick(Minecraft client) {
        if (client.getConnection() != connection) {
            connection = client.getConnection();
            subscribed = false;
            serverReport = TickProfiler.Report.EMPTY;
            clientReport = TickProfiler.Report.EMPTY;
            ProfilerHooks.setClientActive(false);
        }
        if (connection == null) {
            return;
        }
        if (!wanted()) {
            syncFeeds(client);
            return;
        }
        if (++ticks >= REFRESH_TICKS) {
            ticks = 0;
            if (ProfilerHooks.clientActive()) {
                clientReport = ProfilerHooks.CLIENT.report(ProfilerPayloads.ROWS, ProfilerHooks.WINDOW_BUCKETS);
            }
            // Asked again while nothing arrives: the player may have been made an operator since.
            if (effectiveSource() == Source.SERVER && subscribed && !serverReportFresh()) {
                ClientPlayNetworking.send(new ProfilerPayloads.SubscribePayload(true));
            }
        }
        syncFeeds(client);
    }

    /** Switches the server subscription and the client's own timing to match what is being shown. */
    private void syncFeeds(Minecraft client) {
        boolean wantServer = wanted() && client.getConnection() != null && effectiveSource() == Source.SERVER;
        boolean wantClient = wanted() && client.getConnection() != null && effectiveSource() == Source.CLIENT;
        if (wantServer != subscribed && client.getConnection() != null && serverSupported()) {
            ClientPlayNetworking.send(new ProfilerPayloads.SubscribePayload(wantServer));
            subscribed = wantServer;
        }
        if (ProfilerHooks.clientActive() != wantClient) {
            ProfilerHooks.setClientActive(wantClient);
        }
    }

    // ---- overlay ----

    private void renderOverlay(GuiGraphicsExtractor context, net.minecraft.client.DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        if (!isEnabled() || !overlayVisible || client.player == null
                || client.gui.screen() instanceof MacroWorkbenchScreen) {
            return;
        }
        List<ProfilerFormat.OverlayLine> lines = ProfilerFormat.overlay(effectiveSource().label(), report(),
                OVERLAY_ROWS);
        if (lines.isEmpty()) {
            lines = List.of(new ProfilerFormat.OverlayLine(statusLine(), ProfilerFormat.Level.DIM));
        }
        float scale = 0.75f;
        int x = Math.round(6 / scale);
        int y = Math.round(40 / scale);
        int lineHeight = 10;
        int width = 0;
        for (ProfilerFormat.OverlayLine line : lines) {
            width = Math.max(width, client.font.width(line.text()));
        }
        context.pose().pushMatrix();
        context.pose().scale(scale, scale);
        context.fill(x - 3, y - 3, x + width + 3, y + lines.size() * lineHeight + 1, 0x88000000);
        for (ProfilerFormat.OverlayLine line : lines) {
            context.text(client.font, line.text(), x, y, color(line.level()));
            y += lineHeight;
        }
        context.pose().popMatrix();
    }

    static int color(ProfilerFormat.Level level) {
        return switch (level) {
            case HEADER -> 0xFFFFFFFF;
            case OK -> 0xFF8FE388;
            case WARN -> 0xFFF2CC60;
            case BAD -> 0xFFFF7B72;
            case DIM -> 0xFF98A1B3;
            case TEXT -> 0xFFE7EAF0;
        };
    }

    // ---- export and commands ----

    /** Writes the current report to the profiler folder and returns the file, or why it failed. */
    public String export() {
        TickProfiler.Report report = report();
        if (report.ticks() == 0) {
            return "Nothing to export yet.";
        }
        Path folder = Minecraft.getInstance().gameDirectory.toPath().resolve("m0-dev-tools").resolve("profiles");
        Path file = folder.resolve("profile-" + effectiveSource().label().toLowerCase(Locale.ROOT) + "-"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")) + ".txt");
        try {
            Files.createDirectories(folder);
            Files.write(file, ProfilerFormat.lines(effectiveSource().label(), report, ProfilerPayloads.ROWS),
                    StandardCharsets.UTF_8);
            return "Saved " + file;
        } catch (IOException e) {
            return "Could not save: " + e.getMessage();
        }
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("m0profiler")
                        .executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(ProfilerModule::openPanel);
                            return 1;
                        })
                        .then(ClientCommands.literal("on").executes(context -> {
                            setEnabled(true);
                            return say(context.getSource(), "Overlay on. " + statusLine());
                        }))
                        .then(ClientCommands.literal("off").executes(context -> {
                            setEnabled(false);
                            return say(context.getSource(), "Overlay off.");
                        }))
                        .then(ClientCommands.literal("source")
                                .then(ClientCommands.literal("server").executes(context -> {
                                    setSource(Source.SERVER);
                                    return say(context.getSource(), "Showing the server. " + statusLine());
                                }))
                                .then(ClientCommands.literal("client").executes(context -> {
                                    setSource(Source.CLIENT);
                                    return say(context.getSource(), "Showing the client. " + statusLine());
                                })))
                        .then(ClientCommands.literal("export").executes(context ->
                                say(context.getSource(), export())))
                        .then(ClientCommands.literal("report").executes(context -> {
                            List<String> lines = new ArrayList<>(ProfilerFormat.lines(effectiveSource().label(),
                                    report(), 8));
                            lines.forEach(line -> say(context.getSource(), line));
                            return 1;
                        }))));
    }

    private static int say(me.m0dii.platform.command.ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("Profiler", message));
        return 1;
    }

    /** The profiler lives in the Canvas sidebar; every way of opening it opens that tab. */
    public static void openPanel() {
        Minecraft client = Minecraft.getInstance();
        client.gui.setScreen(MacroWorkbenchScreen.create(client.gui.screen(), MacroWorkbenchScreen.Tab.PROFILER));
    }

    // ---- ClickGUI rows ----

    @Override
    public List<String> getSettingsDisplay() {
        return List.of("Toggle: " + (isEnabled() ? "ON" : "OFF"),
                "Source: " + source.label(),
                "Overlay: " + (overlayVisible ? "ON" : "OFF"),
                "Open profiler panel");
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1 -> setSource(source.other());
            case 2 -> overlayVisible = !overlayVisible;
            case 3 -> {
                openPanel();
            }
            default -> {
            }
        }
    }

    @Override
    public java.util.function.UnaryOperator<net.minecraft.client.gui.screens.Screen> screen() {
        return parent -> me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(parent, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.PROFILER);
    }
}
