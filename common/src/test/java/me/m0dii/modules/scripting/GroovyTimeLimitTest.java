package me.m0dii.modules.scripting;

import groovy.lang.Closure;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GroovyTimeLimitTest {
    private static Object run(String source) {
        return new GroovyScriptManager().runScript(source, Map.of(), ScriptJob.detached());
    }

    @Test
    void compiledCodeStillWorksWithTheChecksIn() {
        assertEquals(60, run("""
                int total = 0
                for (int i = 0; i < 4; i++) { int twice = i * 2; total += twice }
                def n = 0
                while (n < 3) { n++; if (n == 2) continue; total += n }
                [1, 2, 3].each { total += it }
                int add(int a) { return a + 38 }
                add(total)
                """));
    }

    @Test
    void aHookIsLimitedPerCallAndNotByTheAgeOfTheScript() throws Exception {
        Closure<?> quick = (Closure<?>) run("return { -> 7 }");
        Closure<?> endless = (Closure<?>) run("return { -> while (true) { } }");
        Thread.sleep(400);
        GroovyTimeLimit.limited(() -> assertEquals(7, quick.call()), 300);
        assertThrows(ScriptExecutionException.class, () -> GroovyTimeLimit.limited(endless::call, 300));
    }

    @Test
    void aStoppedJobEndsALoop() {
        ScriptJob job = new ScriptJob("loop", false, 0L);
        ScriptJob previous = job.begin();
        try {
            job.cancel("was stopped");
            assertThrows(ScriptExecutionException.class, () -> new GroovyScriptManager().runScript("while (true) { }", Map.of(), job));
        } finally {
            job.end(previous);
        }
    }
}
