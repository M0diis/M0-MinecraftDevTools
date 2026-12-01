package me.m0dii.modules.scripting;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JavaScriptScriptManagerTest {

    private final JavaScriptScriptManager manager = new JavaScriptScriptManager();

    private Object run(String script, Map<String, Object> bindings) {
        return manager.runScript(script, bindings);
    }

    private Object run(String script) {
        return run(script, Map.of());
    }

    private String failure(String script) {
        return assertThrows(ScriptExecutionException.class, () -> run(script)).getMessage();
    }

    @Test
    void returnsPlainJavaValues() {
        assertEquals(3L, run("1 + 2"));
        assertEquals(1.5, run("3 / 2"));
        assertEquals("ab", run("'a' + 'b'"));
        assertEquals(true, run("2 > 1"));
        assertEquals(null, run("var x = 1;"));
    }

    @Test
    void returnsTheValueOfTheBranchThatRan() {
        assertEquals("yes", run("if (1 > 0) { 'yes'; } else { 'no'; }"));
    }

    @Test
    void javaStringsBehaveAsJavaScriptStrings() {
        assertEquals(true, run("name === 'Steve' && name.length === 5", Map.of("name", "Steve")));
        assertEquals("1.50", run("Packages.java.lang.String.format('%.2f', 1.5)"));
    }

    @Test
    void reachesJavaClassesThroughPackages() {
        assertEquals(7L, run("Packages.java.lang.Math.max(3, 7)"));
        assertEquals("[a]", run("String(Packages.java.util.List.of('a'))"));
    }

    @Test
    void reachesJavaClassesThroughJavaTypeIncludingNestedOnes() {
        assertEquals(7L, run("Java.type('java.lang.Math').max(3, 7)"));
        assertEquals("java.util.Map$Entry", run("Java.type('java.util.Map.Entry').__javaObject__.getName()"));
        assertTrue(failure("Java.type('no.such.Type')").contains("Java class not found: no.such.Type"));
    }

    /** Rhino alone keeps the first value of such a const and does not parse it in for-of. */
    @Test
    void constGetsAFreshValueOnEveryLoopIteration() {
        assertEquals("012", run("let s = ''; for (let i = 0; i < 3; i++) { const j = i; s += j; } s;"));
        assertEquals("ab", run("let s = ''; for (const x of ['a', 'b']) { s += x; } s;"));
    }

    // The next test pins down a difference from standard JavaScript that the changelog documents. If it starts
    // failing, a Rhino update changed the behaviour: update the changelog.

    @Test
    void wholeNumbersReachObjectParametersAsDoubles() {
        assertTrue(failure("Packages.java.lang.String.format('%d', 5)").contains("java.lang.Double"));
    }

    @Test
    void m0PrintsWholeNumbersWithoutADecimalPoint() {
        ScriptJob job = new ScriptJob("numbers", false, 0L);

        assertEquals("20.0", job.text(20.0));
        manager.runScript("1", Map.of(), job);
        assertEquals("20", job.text(20.0));
        assertEquals("2.5", job.text(2.5));
    }

    @Test
    void loopVariablesAndNestedDeclarationsWorkWithLet() {
        assertEquals("a1,b2,", run("""
                let out = '';
                let n = 0;
                for (let item of items) {
                    let label = item + (++n);
                    out += label + ',';
                }
                out;
                """, Map.of("items", List.of("a", "b"))));
    }

    @Test
    void closuresCaptureAValueDeclaredInTheLoopBody() {
        assertEquals("0,1,2", run("""
                const functions = [];
                for (let i = 0; i < 3; i++) {
                    let mine = i;
                    functions.push(() => mine);
                }
                functions.map(f => f()).join(',');
                """));
    }

    @Test
    void closuresOverTheLoopVariableSeeItsLastValue() {
        assertEquals("3,3,3", run("""
                const functions = [];
                for (let i = 0; i < 3; i++) {
                    functions.push(() => i);
                }
                functions.map(f => f()).join(',');
                """));
    }

    @Test
    void topLevelDeclarationsAreVisibleToFunctionsAndCallbacks() {
        assertEquals(6L, run("""
                const base = 1;
                let extra = 2;
                function total() { return base + extra; }
                [1, 2].forEach(n => { extra += n; });
                total();
                """));
    }

    @Test
    void supportsArrowFunctionsTemplatesAndArrayHelpers() {
        List<String> sent = new ArrayList<>();
        run("['time set day', 'weather clear'].forEach(cmd => sent.add(`/${cmd}`));", Map.of("sent", sent));
        assertEquals(List.of("/time set day", "/weather clear"), sent);
    }

    @Test
    void keepsGlobalsToTheRunThatMadeThem() {
        run("var leaked = 1;");
        assertEquals("undefined", run("typeof leaked"));
    }

    @Test
    void reportsErrorsWithTheirLine() {
        String message = failure("const a = 1;\nnotDefined();");
        assertTrue(message.startsWith("JavaScript error: ReferenceError"), message);
        assertTrue(message.endsWith("(line 2)"), message);
    }

    @Test
    void turnsRunawayRecursionIntoAScriptError() {
        assertTrue(failure("function f() { return f(); } f();").startsWith("JavaScript error"));
    }

    @Test
    void findsSyntaxProblemsWithoutRunningTheScript() {
        assertTrue(JavaScriptScriptManager.findSyntaxProblem("const a = () => 1;\nfor (let x of []) {}").isEmpty());
        JavaScriptScriptManager.SyntaxProblem problem =
                JavaScriptScriptManager.findSyntaxProblem("let a = 1;\nlet b = ;").orElseThrow();
        assertEquals(2, problem.line());
    }

    @Test
    @Timeout(20)
    void stoppingAJobInterruptsALoopThatNeverCallsJava() throws InterruptedException {
        ScriptJob job = new ScriptJob("loop", true, 60_000L);
        List<String> outcome = new ArrayList<>();
        Thread thread = new Thread(() -> {
            try {
                // The script's own catch must not be able to swallow the interruption.
                manager.runScript("while (true) { try { while (true) {} } catch (e) {} }", Map.of(), job);
                outcome.add("returned");
            } catch (ScriptExecutionException e) {
                outcome.add(e.getMessage());
            }
        });
        thread.start();
        Thread.sleep(200);
        job.cancel("was stopped");
        thread.join(10_000);

        assertEquals(List.of("JavaScript script was stopped"), outcome);
    }
}
