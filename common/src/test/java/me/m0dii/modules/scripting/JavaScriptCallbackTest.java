package me.m0dii.modules.scripting;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Functions a script hands to the game must still work after the script has returned. */
class JavaScriptCallbackTest {

    /** Stands in for the server: it keeps the task and runs it after the script has finished. */
    public static final class DeferredExecutor {
        private final List<Runnable> tasks = new ArrayList<>();

        public void execute(Runnable task) {
            tasks.add(task);
        }
    }

    private final JavaScriptScriptManager manager = new JavaScriptScriptManager();

    @Test
    void callbacksStillRunAfterTheScriptReturned() {
        DeferredExecutor server = new DeferredExecutor();
        List<String> output = new ArrayList<>();

        Object result = manager.runScript(
                "const text = 'placed'; server.execute(() => output.add(text)); 'done'",
                Map.of("server", server, "output", output));
        server.tasks.forEach(Runnable::run);

        assertEquals("done", result);
        assertEquals(List.of("placed"), output);
    }

    @Test
    void callbackFromAnotherThreadRuns() throws InterruptedException {
        DeferredExecutor server = new DeferredExecutor();
        List<String> output = new ArrayList<>();
        manager.runScript("server.execute(() => output.add('other thread'))",
                Map.of("server", server, "output", output));

        Thread thread = new Thread(server.tasks.getFirst());
        thread.start();
        thread.join(10_000);

        assertEquals(List.of("other thread"), output);
    }
}
