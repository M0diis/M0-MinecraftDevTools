package me.m0dii.modules.waypoints;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import me.m0dii.platform.command.ClientCommandRegistrationCallback;
import me.m0dii.platform.command.ClientCommands;
import me.m0dii.platform.command.ClientCommandSource;
import net.minecraft.ChatFormatting;
import me.m0dii.utils.ModText;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public class WaypointCommands {

    private WaypointCommands() {
        // Utility class
    }

    public static void register() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) ->
                registerWaypointCommands(dispatcher)
        );
    }

    private static void registerWaypointCommands(CommandDispatcher<ClientCommandSource> dispatcher) {
        dispatcher.register(ClientCommands.literal("waypoint")
                // /waypoint list
                .then(ClientCommands.literal("list")
                        .executes(context -> {
                            WaypointHandler.listWaypoints();
                            return 1;
                        })
                        .then(ClientCommands.argument("page", IntegerArgumentType.integer(1))
                                .executes(context -> {
                                    WaypointHandler.listWaypoints(IntegerArgumentType.getInteger(context, "page"));
                                    return 1;
                                })))

                // /waypoint add
                .then(ClientCommands.literal("add")
                        .executes(context -> {
                            WaypointHandler.addWaypoint();
                            return 1;
                        }))

                // /waypoint track <id|nearest|off>
                .then(ClientCommands.literal("track")
                        .executes(context -> {
                            WaypointHandler.track("nearest");
                            return 1;
                        })
                        .then(ClientCommands.argument("id", StringArgumentType.word())
                                .suggests(waypointIds("nearest", "off"))
                                .executes(context -> {
                                    WaypointHandler.track(StringArgumentType.getString(context, "id"));
                                    return 1;
                                })))

                // /waypoint beams
                .then(ClientCommands.literal("beams")
                        .executes(context -> {
                            WaypointRenderer.setBeams(!WaypointRenderer.isBeams());
                            me.m0dii.modules.state.ModuleStateStore.onSettingsChanged(WaypointModule.INSTANCE);
                            context.getSource().sendFeedback(Component.literal("Waypoint beams "
                                    + (WaypointRenderer.isBeams() ? "on" : "off")));
                            return 1;
                        }))

                // /waypoint claim  (assign waypoints saved by older versions to this world)
                .then(ClientCommands.literal("claim")
                        .executes(context -> {
                            WaypointHandler.claimUnassignedWaypoints();
                            return 1;
                        }))

                // /waypoint gui
                .then(ClientCommands.literal("gui")
                        .executes(context -> {
                            if (context.getSource().getClient().gui.screen() == null) {
                                context.getSource().getClient().execute(() ->
                                        context.getSource().getClient().gui.setScreen(me.m0dii.modules.macros.gui.MacroWorkbenchScreen.create(null, me.m0dii.modules.macros.gui.MacroWorkbenchScreen.Tab.WAYPOINTS))
                                );
                            }
                            return 1;
                        }))

                // /waypoint render [toggle]
                .then(ClientCommands.literal("render")
                        .executes(context -> {
                            WaypointRenderer.setEnabled(!WaypointRenderer.isEnabled());
                            String status = WaypointRenderer.isEnabled() ? "enabled" : "disabled";
                            if (context.getSource().getPlayer() != null) {
                                context.getSource().getPlayer().sendSystemMessage(
                                        Component.literal("Waypoint rendering " + status)
                                                .withStyle(WaypointRenderer.isEnabled()
                                                        ? ChatFormatting.GREEN
                                                        : ChatFormatting.RED));
                            }
                            return 1;
                        }))

                // /waypoint tp <id>
                .then(ClientCommands.literal("tp")
                        .then(ClientCommands.argument("id", StringArgumentType.word())
                                .suggests(waypointIds())
                                .executes(context -> {
                                    String id = StringArgumentType.getString(context, "id");
                                    WaypointHandler.teleportToWaypoint(id);
                                    return 1;
                                })))

                // /waypoint delete <id>
                .then(ClientCommands.literal("delete")
                        .then(ClientCommands.argument("id", StringArgumentType.word())
                                .suggests(waypointIds())
                                .executes(context -> {
                                    String id = StringArgumentType.getString(context, "id");
                                    WaypointHandler.deleteWaypoint(id);
                                    return 1;
                                })))

                // /waypoint category list | show <category> | hide <category> | set <id> <category>
                .then(ClientCommands.literal("category")
                        .then(ClientCommands.literal("list").executes(context -> {
                            context.getSource().sendFeedback(ModText.line("Waypoints", "Categories: "
                                    + String.join(", ", WaypointHandler.categories()) + ". Hidden: "
                                    + (WaypointHandler.HIDDEN_CATEGORIES.isEmpty() ? "none"
                                    : String.join(", ", WaypointHandler.HIDDEN_CATEGORIES))));
                            return 1;
                        }))
                        .then(ClientCommands.literal("show")
                                .then(ClientCommands.argument("category", StringArgumentType.greedyString())
                                        .suggests(categories())
                                        .executes(context -> {
                                            WaypointHandler.setCategoryShown(
                                                    StringArgumentType.getString(context, "category"), true);
                                            me.m0dii.modules.state.ModuleStateStore.onSettingsChanged(me.m0dii.modules.map.WorldMapModule.INSTANCE);
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("hide")
                                .then(ClientCommands.argument("category", StringArgumentType.greedyString())
                                        .suggests(categories())
                                        .executes(context -> {
                                            WaypointHandler.setCategoryShown(
                                                    StringArgumentType.getString(context, "category"), false);
                                            me.m0dii.modules.state.ModuleStateStore.onSettingsChanged(me.m0dii.modules.map.WorldMapModule.INSTANCE);
                                            return 1;
                                        })))
                        .then(ClientCommands.literal("set")
                                .then(ClientCommands.argument("id", StringArgumentType.word())
                                        .suggests(waypointIds())
                                        .then(ClientCommands.argument("category", StringArgumentType.greedyString())
                                                .suggests(categories())
                                                .executes(context -> {
                                                    boolean done = WaypointHandler.setCategory(
                                                            StringArgumentType.getString(context, "id"),
                                                            StringArgumentType.getString(context, "category"));
                                                    context.getSource().sendFeedback(ModText.line("Waypoints", done
                                                            ? "Category set."
                                                            : "No such waypoint, or the name is empty or over 24 characters."));
                                                    return 1;
                                                })))))

                // /waypoint rename <id> <name>
                .then(ClientCommands.literal("rename")
                        .then(ClientCommands.argument("id", StringArgumentType.word())
                                .suggests(waypointIds())
                                .then(ClientCommands.argument("name", StringArgumentType.greedyString())
                                        .executes(context -> {
                                            String id = StringArgumentType.getString(context, "id");
                                            String name = StringArgumentType.getString(context, "name");
                                            WaypointHandler.renameWaypoint(id, name);
                                            return 1;
                                        }))))
        );
    }

    private static SuggestionProvider<ClientCommandSource> categories() {
        return (context, builder) -> {
            String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String category : WaypointHandler.categories()) {
                if (category.toLowerCase(Locale.ROOT).startsWith(typed)) {
                    builder.suggest(category);
                }
            }
            return builder.buildFuture();
        };
    }

    /** Ids of this world's waypoints, with the name as tooltip; typing part of a name finds the id too. */
    private static SuggestionProvider<ClientCommandSource> waypointIds(String... keywords) {
        return (context, builder) -> {
            String typed = builder.getRemaining().toLowerCase(Locale.ROOT);
            for (String keyword : keywords) {
                if (keyword.startsWith(typed)) {
                    builder.suggest(keyword);
                }
            }
            for (WaypointHandler.Waypoint waypoint : WaypointHandler.getWaypoints()) {
                if (waypoint.id.toLowerCase(Locale.ROOT).startsWith(typed)
                        || waypoint.name.toLowerCase(Locale.ROOT).contains(typed)) {
                    builder.suggest(waypoint.id, Component.literal(String.format(Locale.ROOT, "%s (%.0f, %.0f, %.0f)",
                            waypoint.name, waypoint.position.x, waypoint.position.y, waypoint.position.z)));
                }
            }
            return builder.buildFuture();
        };
    }
}
