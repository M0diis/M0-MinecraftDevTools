package me.m0dii.modules.actionrunner;

import me.m0dii.utils.ModText;
import me.m0dii.platform.command.ClientCommandSource;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ActionRunnerModule {
    private static final ActionRunnerModule INSTANCE = new ActionRunnerModule();
    private final List<Action> queue = new ArrayList<>();
    private final List<KeyMapping> heldKeys = new ArrayList<>();
    private boolean running = false;
    private int currentIndex = 0;
    private int globalTick = 0;

    public static ActionRunnerModule getInstance() {
        return INSTANCE;
    }

    public void addAction(Action action) {
        queue.add(action);
    }

    public void clear() {
        queue.clear();
        running = false;
        currentIndex = 0;
    }

    public void run(ServerPlayer player) {
        if (queue.isEmpty() || running) {
            return;
        }
        running = true;
        currentIndex = 0;
        player.sendSystemMessage(ModText.line("ActionRunner", "Running queued actions..."));
    }

    public void runClient(ClientCommandSource source) {
        if (queue.isEmpty() || running) {
            return;
        }
        running = true;
        queue.sort(Comparator.comparingInt(Action::delayTicks));
        currentIndex = 0;
        globalTick = 0; // Reset global tick on run
        source.sendFeedback(ModText.line("ActionRunner", "Running queued actions..."));
    }

    /** The sneak and jump actions press their key for one tick. */
    private void releaseKeys() {
        heldKeys.forEach(key -> key.setDown(false));
        heldKeys.clear();
    }

    private void press(KeyMapping key) {
        key.setDown(true);
        heldKeys.add(key);
    }

    /** Stops a run when leaving a world; the queue is kept for the next {@code run}. */
    public void onDisconnect() {
        releaseKeys();
        running = false;
        currentIndex = 0;
    }

    public void onClientTick() {
        releaseKeys();
        if (!running || currentIndex >= queue.size()) {
            return;
        }
        globalTick++;
        var mc = Minecraft.getInstance();
        var player = mc.player;
        var manager = mc.gameMode;
        if (player == null || manager == null) {
            return;
        }
        boolean executedAny = false;
        // Execute all actions whose delay matches the current global tick
        while (currentIndex < queue.size()) {
            Action action = queue.get(currentIndex);
            if (action.delayTicks == globalTick) {
                executeAction(action, mc, player, manager, globalTick);
                currentIndex++;
                executedAny = true;
            } else if (action.delayTicks < globalTick) {
                // If somehow missed, execute immediately
                executeAction(action, mc, player, manager, globalTick);
                currentIndex++;
                executedAny = true;
            } else {
                // Next action is for a future tick
                break;
            }
        }
        if (currentIndex >= queue.size() && executedAny) {
            player.sendSystemMessage(ModText.line("ActionRunner", "All actions executed."));
            clear();
        }
    }

    private void executeAction(Action action, Minecraft mc, LocalPlayer player, MultiPlayerGameMode manager, int tick) {
        switch (action.type) {
            case ITEM_USE -> {
                manager.useItem(player, InteractionHand.MAIN_HAND);
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed ITEM_USE at tick " + tick));
            }
            case ITEM_USE_OFFHAND -> {
                manager.useItem(player, InteractionHand.OFF_HAND);
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed ITEM_USE_OFFHAND at tick " + tick));
            }
            case LEFT_CLICK -> {
                var crosshair = mc.hitResult;
                if (crosshair != null && crosshair.getType() == HitResult.Type.BLOCK) {
                    var blockHit = (BlockHitResult) crosshair;
                    manager.startDestroyBlock(blockHit.getBlockPos(), blockHit.getDirection());
                    player.sendSystemMessage(ModText.line("ActionRunner", "Executed LEFT_CLICK on block at tick " + tick));
                } else {
                    player.sendSystemMessage(ModText.line("ActionRunner", "No block to LEFT_CLICK at tick " + tick));
                }
            }
            case SNEAK -> {
                press(mc.options.keyShift);
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed SNEAK at tick " + tick));
            }
            case JUMP -> {
                press(mc.options.keyJump);
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed JUMP at tick " + tick));
            }
            case DROP -> {
                mc.gameMode.dropItem(player, false);
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed DROP at tick " + tick));
            }
            case COMMAND -> {
                String command = action.command != null && action.command.startsWith("/") ? action.command.substring(1) : action.command;
                player.connection.sendCommand(command);
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed COMMAND: /" + command + " at tick " + tick));
            }
            case SWAP_OFFHAND -> {
                player.connection.send(new ServerboundPlayerActionPacket(
                        ServerboundPlayerActionPacket.Action.SWAP_ITEM_WITH_OFFHAND, BlockPos.ZERO, Direction.DOWN));
                player.sendSystemMessage(ModText.line("ActionRunner", "Executed SWAP_OFFHAND at tick " + tick));
            }
            case SELECT_HOTBAR_SLOT -> {
                if (action.command == null) {
                    player.sendSystemMessage(ModText.line("ActionRunner", "No slot provided for SELECT_HOTBAR_SLOT at tick " + tick));
                    break;
                }
                try {
                    int slot = Integer.parseInt(action.command);
                    if (slot >= 0 && slot <= 8) {
                        mc.player.getInventory().setSelectedSlot(slot);
                        player.sendSystemMessage(ModText.line("ActionRunner", "Selected hotbar slot " + slot + " at tick " + tick));
                    } else {
                        player.sendSystemMessage(ModText.line("ActionRunner", "Invalid hotbar slot: " + slot + " at tick " + tick));
                    }
                } catch (NumberFormatException e) {
                    player.sendSystemMessage(ModText.line("ActionRunner", "Invalid hotbar slot command: " + action.command + " at tick " + tick));
                }
            }
        }
    }

    public Iterable<Action> getActions() {
        return queue;
    }

    public record Action(int delayTicks, Type type, String command, Map<String, String> params) {
        public Action(int delayTicks, Type type, String command) {
            this(delayTicks, type, command, new HashMap<>());
        }

        public enum Type {
            ITEM_USE,
            ITEM_USE_OFFHAND,
            LEFT_CLICK,
            SNEAK,
            JUMP,
            DROP,
            COMMAND,
            SWAP_OFFHAND,
            SELECT_HOTBAR_SLOT
        }

        public String getActionInfo() {
            String info = "Type: " + type.name();
            if (command != null) {
                info += ", Command/Param: " + command;
            }
            if (!params.isEmpty()) {
                info += ", Params: " + params;
            }
            return info;
        }
    }
}
