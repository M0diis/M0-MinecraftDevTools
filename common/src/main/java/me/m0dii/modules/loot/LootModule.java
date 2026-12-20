package me.m0dii.modules.loot;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import me.m0dii.modules.Module;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommandSource;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.network.ClientPlayNetworking;
import me.m0dii.utils.KeybindCatalog;
import me.m0dii.utils.ModText;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Loot table viewer and roll simulator: look at a block, a chest or a mob (or name a table) and see what it can
 * give, how likely each thing is, and what comes out when the real table is rolled thousands of times. The tables
 * live on the server, so the mod has to be there and the player needs operator rights; singleplayer has both.
 */
public final class LootModule extends Module {
    public static final LootModule INSTANCE = new LootModule();

    private static final int[] ROLL_CHOICES = {1, 100, 1000, 10_000, 50_000};

    /** What the viewer shows: the server's reply, read. */
    public record View(LootPayloads.ReplyPayload reply, LootAnalysis.Table table, LootAnalysis.Expected expected) {
        public boolean hasTable() {
            return !reply.json().isEmpty();
        }
    }

    private @Nullable View view;
    private LootPayloads.@Nullable RequestPayload last;
    private int rolls = 1000;
    private boolean killedByPlayer = true;
    private boolean useHeldItem = true;
    private boolean openOnReply;

    private LootModule() {
        super("loot_viewer", "Loot Viewer", true);
    }

    @Override
    public void register() {
        ClientPlayNetworking.registerGlobalReceiver(LootPayloads.ReplyPayload.ID, (payload, context) ->
                context.client().execute(() -> onReply(payload)));
        registerPressedKeybind(KeybindCatalog.LOOT_SCREEN.translationKey(), InputConstants.Type.KEYBOARD,
                KeybindCatalog.LOOT_SCREEN.defaultKey(), client -> {
                    if (client.gui.screen() == null) {
                        String problem = lookAt(client);
                        if (!problem.isEmpty()) {
                            client.gui.setScreen(new LootScreen(null));
                        }
                    }
                });
        registerCommands();
    }

    // ---- state ----

    public @Nullable View view() {
        return view;
    }

    public int rolls() {
        return rolls;
    }

    public void cycleRolls() {
        for (int i = 0; i < ROLL_CHOICES.length; i++) {
            if (ROLL_CHOICES[i] == rolls) {
                rolls = ROLL_CHOICES[(i + 1) % ROLL_CHOICES.length];
                return;
            }
        }
        rolls = ROLL_CHOICES[0];
    }

    public void setRolls(int rolls) {
        this.rolls = Math.clamp(rolls, 1, LootPayloads.MAX_ROLLS);
    }

    public boolean killedByPlayer() {
        return killedByPlayer;
    }

    public void setKilledByPlayer(boolean value) {
        this.killedByPlayer = value;
    }

    public boolean useHeldItem() {
        return useHeldItem;
    }

    public void setUseHeldItem(boolean value) {
        this.useHeldItem = value;
    }

    public boolean canAsk() {
        return Minecraft.getInstance().getConnection() != null
                && ClientPlayNetworking.canSend(LootPayloads.RequestPayload.ID);
    }

    // ---- asking ----

    /** Rolls the table of the last request again with the current settings. */
    public String again() {
        if (last == null) {
            return "Look at something first.";
        }
        return send(new LootPayloads.RequestPayload(last.action(), last.id(), last.pos(), last.entityId(), rolls,
                killedByPlayer, useHeldItem));
    }

    /** Asks about whatever the crosshair is on. Returns why it could not, or an empty string. */
    public String lookAt(Minecraft client) {
        HitResult hit = client.hitResult;
        if (hit instanceof EntityHitResult entityHit) {
            openOnReply = true;
            return send(new LootPayloads.RequestPayload(LootPayloads.Action.ENTITY, "", BlockPos.ZERO,
                    entityHit.getEntity().getId(), rolls, killedByPlayer, useHeldItem));
        }
        if (hit instanceof BlockHitResult blockHit && blockHit.getType() != HitResult.Type.MISS) {
            openOnReply = true;
            return send(new LootPayloads.RequestPayload(LootPayloads.Action.BLOCK, "", blockHit.getBlockPos(), 0,
                    rolls, killedByPlayer, useHeldItem));
        }
        return "Look at a block or an entity first.";
    }

    public String table(String id) {
        openOnReply = true;
        return send(new LootPayloads.RequestPayload(LootPayloads.Action.TABLE, id, BlockPos.ZERO, 0, rolls,
                killedByPlayer, useHeldItem));
    }

    private String send(LootPayloads.RequestPayload request) {
        if (!canAsk()) {
            return "The loot viewer needs this mod on the server.";
        }
        last = request;
        ClientPlayNetworking.send(request);
        return "";
    }

    private void onReply(LootPayloads.ReplyPayload reply) {
        Minecraft client = Minecraft.getInstance();
        if (!reply.ids().isEmpty()) {
            say(Component.literal("Loot tables (click one):"));
            for (String id : reply.ids()) {
                say(Component.literal("  " + id).withStyle(style -> style
                        .withClickEvent(new ClickEvent.RunCommand("/m0loot table " + id))));
            }
            return;
        }
        if (reply.json().isEmpty()) {
            say(Component.literal(reply.message().isEmpty() ? "Nothing to show." : reply.message()));
            return;
        }
        try {
            LootAnalysis.Table table = LootAnalysis.parse(reply.json());
            view = new View(reply, table, LootAnalysis.expected(table));
        } catch (RuntimeException e) {
            say(Component.literal("The loot table could not be read: " + e.getMessage()));
            return;
        }
        if (openOnReply || client.gui.screen() instanceof LootScreen) {
            openOnReply = false;
            if (!(client.gui.screen() instanceof LootScreen)) {
                client.gui.setScreen(new LootScreen(client.gui.screen()));
            }
        }
    }

    private static void say(Component message) {
        Minecraft client = Minecraft.getInstance();
        if (client.player != null) {
            client.player.sendSystemMessage(message);
        }
    }

    // ---- commands ----

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> dispatcher.register(
                ClientCommands.literal("m0loot")
                        .executes(context -> {
                            Minecraft client = context.getSource().getClient();
                            client.execute(() -> client.gui.setScreen(new LootScreen(client.gui.screen())));
                            return 1;
                        })
                        .then(ClientCommands.literal("look").executes(context -> {
                            String problem = lookAt(context.getSource().getClient());
                            return problem.isEmpty() ? 1 : say(context.getSource(), problem);
                        }))
                        .then(ClientCommands.literal("table")
                                .then(ClientCommands.argument("id", StringArgumentType.greedyString())
                                        .executes(context -> {
                                            String problem = table(StringArgumentType.getString(context, "id").trim());
                                            return problem.isEmpty() ? 1 : say(context.getSource(), problem);
                                        })))
                        .then(ClientCommands.literal("list")
                                .executes(context -> list(context.getSource(), ""))
                                .then(ClientCommands.argument("filter", StringArgumentType.greedyString())
                                        .executes(context -> list(context.getSource(),
                                                StringArgumentType.getString(context, "filter").trim()))))
                        .then(ClientCommands.literal("roll")
                                .then(ClientCommands.argument("times", IntegerArgumentType.integer(1,
                                                LootPayloads.MAX_ROLLS))
                                        .executes(context -> {
                                            setRolls(IntegerArgumentType.getInteger(context, "times"));
                                            String problem = again();
                                            return problem.isEmpty() ? 1 : say(context.getSource(), problem);
                                        })))));
    }

    private int list(ClientCommandSource source, String filter) {
        if (!canAsk()) {
            return say(source, "The loot viewer needs this mod on the server.");
        }
        ClientPlayNetworking.send(new LootPayloads.RequestPayload(LootPayloads.Action.LIST, filter, BlockPos.ZERO, 0,
                0, false, false));
        return 1;
    }

    private static int say(ClientCommandSource source, String message) {
        source.sendFeedback(ModText.line("Loot", message));
        return 1;
    }

    // ---- ClickGUI ----

    @Override
    public List<String> getSettingsDisplay() {
        return List.of("Toggle: " + (isEnabled() ? "ON" : "OFF"), "Look at target (crosshair)", "Open viewer",
                "Rolls: " + rolls, "Killed by player: " + (killedByPlayer ? "ON" : "OFF"),
                "Use held item: " + (useHeldItem ? "ON" : "OFF"));
    }

    @Override
    public void onSettingSelected(int settingIndex) {
        Minecraft client = Minecraft.getInstance();
        switch (settingIndex) {
            case 0 -> toggleEnabled();
            case 1 -> lookAt(client);
            case 2 -> client.gui.setScreen(new LootScreen(client.gui.screen()));
            case 3 -> cycleRolls();
            case 4 -> killedByPlayer = !killedByPlayer;
            case 5 -> useHeldItem = !useHeldItem;
            default -> {
            }
        }
    }

    @Override
    public java.util.function.UnaryOperator<net.minecraft.client.gui.screens.Screen> screen() {
        return LootScreen::new;
    }
}
