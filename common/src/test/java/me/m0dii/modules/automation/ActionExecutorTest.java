package me.m0dii.modules.automation;

import org.jspecify.annotations.NonNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ActionExecutorTest {
    @Test
    void dispatchesAllSupportedActionTypes() {
        RecordingBridge bridge = new RecordingBridge();
        ActionExecutor executor = new ActionExecutor(bridge);

        AutomationRule rule = new AutomationRule();
        rule.actions = List.of(
                AutomationRule.Action.macro("macro_{event.clientTick}"),
                AutomationRule.Action.script("{event.scriptFile}"),
                AutomationRule.Action.command("/say {event.message}"),
                AutomationRule.Action.toggleModule("{event.moduleId}")
        );
        rule.actions.get(3).argument = "{event.state}";

        AutomationEvent event = new AutomationEvent(
                AutomationEventType.TICK_INTERVAL,
                1_000L,
                20L,
                Map.of(
                        "tick", 20L,
                        "scriptFile", "hello.kts",
                        "message", "hi",
                        "moduleId", "xray",
                        "state", "off"
                )
        );

        ActionExecutor.ActionResult result = executor.execute(rule, event);

        assertTrue(result.success());
        assertEquals(List.of(
                "macro:macro_20",
                "script:hello.kts",
                "command:/say hi",
                "toggle:xray:false"
        ), bridge.calls);
        assertTrue(bridge.lastScriptContext.containsKey("event"));
        assertTrue(bridge.lastScriptContext.containsKey("client"));
        assertTrue(bridge.lastScriptContext.containsKey("player"));
        assertTrue(bridge.lastScriptContext.containsKey("world"));
        assertSame(event, bridge.lastScriptContext.get("event"));
    }

    @Test
    void waitDelaysLaterActionsAndGuardsSkipActions() {
        List<Runnable> scheduled = new ArrayList<>();
        List<Integer> waits = new ArrayList<>();
        RecordingBridge bridge = new RecordingBridge() {
            @Override
            public boolean runLater(int ticks, @NonNull Runnable task) {
                waits.add(ticks);
                scheduled.add(task);
                return true;
            }
        };
        ActionExecutor executor = new ActionExecutor(bridge);
        executor.setGuardEvaluator((conditions, mode, event) -> false);

        AutomationRule rule = new AutomationRule();
        AutomationRule.Action wait = new AutomationRule.Action();
        wait.type = AutomationActionType.WAIT_TICKS;
        wait.target = "40";
        AutomationRule.Action guarded = AutomationRule.Action.command("/say never");
        guarded.onlyIf = List.of(new AutomationRule.Condition());
        rule.actions = List.of(AutomationRule.Action.command("/say first"), wait, AutomationRule.Action.command("/say later"), guarded);

        AutomationEvent event = new AutomationEvent(AutomationEventType.TICK_INTERVAL, 1_000L, 20L, Map.of());
        ActionExecutor.ActionResult result = executor.execute(rule, event);

        assertTrue(result.success());
        assertEquals(List.of("command:/say first"), bridge.calls);
        assertEquals(List.of(40), waits);
        scheduled.getFirst().run();
        assertEquals(List.of("command:/say first", "command:/say later"), bridge.calls);
    }

    @Test
    void disablingARuleStopsWhatWaitsInIt() {
        List<Runnable> scheduled = new ArrayList<>();
        RecordingBridge bridge = new RecordingBridge() {
            @Override
            public boolean runLater(int ticks, @NonNull Runnable task) {
                return scheduled.add(task);
            }
        };
        ActionExecutor executor = new ActionExecutor(bridge);
        executor.setRuleActive(id -> false);
        AutomationRule rule = new AutomationRule();
        rule.enabled = true;
        AutomationRule.Action wait = new AutomationRule.Action();
        wait.type = AutomationActionType.WAIT_TICKS;
        wait.target = "40";
        rule.actions = List.of(wait, AutomationRule.Action.command("/say later"));
        executor.execute(rule, new AutomationEvent(AutomationEventType.TICK_INTERVAL, 1_000L, 20L, Map.of()));
        scheduled.getFirst().run();
        assertEquals(List.of(), bridge.calls);
    }

    @Test
    void textFromAnEventIsNotExpandedAgain() {
        RecordingBridge bridge = new RecordingBridge();
        AutomationRule rule = new AutomationRule();
        rule.actions = List.of(AutomationRule.Action.command("/say {event.message} {NoAI:1b}"));
        new ActionExecutor(bridge).execute(rule, new AutomationEvent(AutomationEventType.TICK_INTERVAL, 1_000L, 20L,
                Map.of("message", "{event.secret}", "secret", "leaked")));
        assertEquals(List.of("command:/say {event.secret} {NoAI:1b}"), bridge.calls);
    }

    private static class RecordingBridge implements ActionExecutor.Bridge {
        private final List<String> calls = new ArrayList<>();
        private Map<String, Object> lastScriptContext = Map.of();

        @Override
        public boolean runMacro(@NonNull String macroId) {
            calls.add("macro:" + macroId);
            return true;
        }

        @Override
        public ActionExecutor.ActionResult runScript(@NonNull String scriptFile, @NonNull Map<String, Object> context) {
            calls.add("script:" + scriptFile);
            lastScriptContext = context;
            return ActionExecutor.ActionResult.ok("script ok");
        }

        @Override
        public boolean sendClientCommand(@NonNull String command) {
            calls.add("command:" + command);
            return true;
        }

        @Override
        public boolean toggleModule(@NonNull String moduleId, Boolean enabledState) {
            calls.add("toggle:" + moduleId + ":" + enabledState);
            return true;
        }

        @Override
        public net.minecraft.client.Minecraft client() {
            return null;
        }

        @Override
        public net.minecraft.client.player.LocalPlayer player() {
            return null;
        }

        @Override
        public net.minecraft.client.multiplayer.ClientLevel world() {
            return null;
        }
    }
}
