package me.m0dii.selftest;

import com.mojang.brigadier.tree.CommandNode;
import me.m0dii.platform.Platform;
import me.m0dii.platform.event.ServerLifecycleEvents;
import me.m0dii.platform.event.ServerTickEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.PermissionSet;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/**
 * The dedicated server half of the self test: the mod loads without any client classes, its server events fire, and
 * its server commands exist and every player may use them.
 * <p>
 * Run with {@code ./gradlew :fabric:runServerSelfTest} or {@code :neoforge:runServerSelfTest}. These use the game test
 * server, which closes itself.
 */
public final class ServerSelfTest {
    private static final List<String> COMMANDS = List.of("anvil", "cartography", "craft", "ec", "grindstone", "loom",
            "smithing", "stonecutter", "trash", "mobai", "mobdrops");

    private static final List<String> REPORT = new ArrayList<>();
    private static int failures;
    private static boolean ticked;

    private ServerSelfTest() {
    }

    public static void start() {
        ServerLifecycleEvents.SERVER_STARTED.register(ServerSelfTest::checkCommands);
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (!ticked) {
                ticked = true;
                record("server tick event fires", true);
                write();
            }
        });
    }

    private static void checkCommands(MinecraftServer server) {
        record("server started event fires", true);
        CommandSourceStack operator = server.createCommandSourceStack();
        CommandSourceStack player = operator.withPermission(PermissionSet.NO_PERMISSIONS);
        for (String name : COMMANDS) {
            CommandNode<CommandSourceStack> node = server.getCommands().getDispatcher().getRoot().getChild(name);
            record("/" + name + " is registered", node != null);
            if (node != null) {
                record("/" + name + " is open to operators", node.canUse(operator));
                record("/" + name + " is open to ordinary players", node.canUse(player));
            }
        }
    }

    private static void record(String name, boolean passed) {
        if (!passed) {
            failures++;
        }
        String line = (passed ? "PASS " : "FAIL ") + name;
        REPORT.add(line);
        System.out.println("[ServerSelfTest] " + line);
    }

    private static void write() {
        List<String> lines = new ArrayList<>(REPORT);
        // The started event must have run before the first tick; otherwise the command checks never happened.
        if (!lines.contains("PASS server started event fires")) {
            lines.add("FAIL server started event never fired");
            failures++;
        }
        lines.add("SUMMARY loader=" + Platform.loaderName() + " server failures=" + failures);
        try {
            Files.write(Platform.gameDir().resolve("selftest-report.txt"), lines);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
