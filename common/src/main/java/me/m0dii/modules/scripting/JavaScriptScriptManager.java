package me.m0dii.modules.scripting;

import net.minecraft.client.Minecraft;
import org.mozilla.javascript.*;
import org.mozilla.javascript.Context;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * JavaScript via Mozilla Rhino.
 * <p>
 * Every run gets its own global scope, so scripts don't leak globals into each other. Java is reached through
 * {@code Java.type('java.lang.String')} or Rhino's {@code Packages.java.lang.String}.
 * <p>
 * Scripts are interpreted so that Rhino reports progress while they run: that is how {@code /runscript stop} and
 * timeouts interrupt even a loop that never calls back into Java. Functions handed to the game, such as
 * {@code server.execute(() => ...)}, keep working after the script has returned; each such call gets the same time
 * limit as a script on the game thread.
 * <p>
 * Rhino covers only part of modern JavaScript: no classes, no {@code async}, no spread in calls, and functions
 * created in a {@code for (let ...)} loop all see the loop variable's last value. Numbers passed to a Java
 * {@code Object} parameter arrive as doubles, so {@code String.format} needs {@code %.0f} rather than {@code %d}.
 * See {@link RhinoConst} for how {@code const} is handled.
 */
public class JavaScriptScriptManager implements ScriptManager {
    private static final String SOURCE_NAME = "script";
    private static final String JOB = "m0dev.job";
    private static final String DEADLINE = "m0dev.deadline";
    private static final int OBSERVE_EVERY_INSTRUCTIONS = 10_000;
    /** Turns runaway recursion into a script error before the Java stack overflows. */
    private static final int MAX_STACK_DEPTH = 1_000;

    private static final ContextFactory FACTORY = new ScriptContextFactory();

    @Override
    public String languageName() {
        return "JavaScript";
    }

    @Override
    public Object runScript(String script, Map<String, Object> bindings, ScriptJob job) {
        Context context = FACTORY.enterContext();
        Object previousJob = context.getThreadLocal(JOB);
        context.putThreadLocal(JOB, job);
        job.useWholeNumberText();
        try {
            ModuleLoader loader = new ModuleLoader(context, bindings);
            ScriptableObject scope = loader.newScope(job.name());
            String source = script == null ? "" : RhinoConst.toLet(JsModuleSyntax.transform(script));
            return toJava(context.evaluateString(scope, source, SOURCE_NAME, 1, null));
        } catch (Interrupted e) {
            throw new ScriptExecutionException(
                    "JavaScript script " + (job.cancelReason() == null ? "was stopped" : job.cancelReason()), e);
        } catch (WrappedException e) {
            // An exception thrown by Java code the script called, e.g. m0.sleep on the game thread.
            if (e.getWrappedException() instanceof ScriptExecutionException scriptError) {
                throw scriptError;
            }
            throw new ScriptExecutionException(describe(e), e);
        } catch (RhinoException e) {
            throw new ScriptExecutionException(describe(e), e);
        } catch (RuntimeException e) {
            throw ScriptExecutionException.wrap(languageName(), e);
        } finally {
            context.putThreadLocal(JOB, previousJob);
            Context.exit();
        }
    }

    public Object runScript(String script) {
        Map<String, Object> context = new HashMap<>();
        Minecraft client = Minecraft.getInstance();
        context.put("client", client);
        context.put("source", client.player);
        context.put("player", client.player);
        context.put("world", client.level);
        context.put("options", client.options);
        context.put("server", client.getSingleplayerServer());
        return runScript(script, context);
    }

    /** A syntax error, positioned for the script editor. Lines and columns start at 1. */
    public record SyntaxProblem(int line, int column, String message) {
    }

    /** Parses without running. */
    public static Optional<SyntaxProblem> findSyntaxProblem(String source) {
        CompilerEnvirons environment = new CompilerEnvirons();
        environment.setLanguageVersion(Context.VERSION_ES6);
        try {
            new Parser(environment).parse(source == null ? "" : RhinoConst.toLet(JsModuleSyntax.transform(source)), SOURCE_NAME, 1);
            return Optional.empty();
        } catch (EvaluatorException e) {
            return Optional.of(new SyntaxProblem(Math.max(1, e.lineNumber()), Math.max(1, e.columnNumber()),
                    e.details()));
        }
    }

    /**
     * {@code require("lib/utils")}: runs another script file once per run and returns its {@code exports}. Every
     * module gets its own scope (plus the same {@code m0}, {@code player} and so on), so variables do not leak.
     */
    private static final class ModuleLoader {
        private final Context context;
        private final Map<String, Object> bindings;
        private final Map<String, Object> cache = new java.util.HashMap<>();
        private final java.util.ArrayDeque<String> loading = new java.util.ArrayDeque<>();

        private ModuleLoader(Context context, Map<String, Object> bindings) {
            this.context = context;
            this.bindings = bindings;
        }

        /** A fresh scope for the script called {@code name}, with {@code require}, {@code module} and {@code exports}. */
        private ScriptableObject newScope(String name) {
            ScriptableObject scope = context.initStandardObjects();
            defineJava(context, scope);
            if (bindings != null) {
                for (Map.Entry<String, Object> entry : bindings.entrySet()) {
                    ScriptableObject.putProperty(scope, entry.getKey(), Context.javaToJS(entry.getValue(), scope, context));
                }
            }
            Scriptable module = context.newObject(scope);
            Scriptable exports = context.newObject(scope);
            ScriptableObject.putProperty(module, "exports", exports);
            ScriptableObject.putProperty(scope, "module", module);
            ScriptableObject.putProperty(scope, "exports", exports);
            ScriptableObject.putProperty(scope, "require", new BaseFunction(scope, ScriptableObject.getFunctionPrototype(scope)) {
                @Override
                public Object call(Context cx, Scriptable callScope, Scriptable thisObject, Object[] args) {
                    if (args.length != 1) {
                        throw ScriptRuntime.typeError("require expects one module name");
                    }
                    return require(name, Context.toString(args[0]));
                }
            });
            return scope;
        }

        private Object require(String from, String request) {
            String name;
            try {
                name = ScriptStorage.resolveModule(from, request, ScriptTypes.JAVASCRIPT_EXT);
            } catch (java.io.IOException e) {
                throw ScriptRuntime.typeError(e.getMessage());
            }
            if (!ScriptTypes.isJavaScript(name)) {
                throw ScriptRuntime.typeError("Only JavaScript files can be imported from JavaScript: " + request
                        + " (use m0.run(\"" + request + "\") to run a script in another language)");
            }
            if (cache.containsKey(name)) {
                return cache.get(name);
            }
            if (loading.contains(name)) {
                throw ScriptRuntime.typeError("Import cycle: " + String.join(" -> ", loading) + " -> " + name);
            }
            String source;
            try {
                source = ScriptStorage.readScript(name);
            } catch (java.io.IOException e) {
                throw ScriptRuntime.typeError("Cannot find module '" + request + "' (looked for " + name + ")");
            }
            loading.addLast(name);
            try {
                ScriptableObject scope = newScope(name);
                context.evaluateString(scope, RhinoConst.toLet(JsModuleSyntax.transform(source)), name, 1, null);
                Object module = ScriptableObject.getProperty(scope, "module");
                Object exports = module instanceof Scriptable m ? ScriptableObject.getProperty(m, "exports")
                        : ScriptableObject.getProperty(scope, "exports");
                cache.put(name, exports);
                return exports;
            } finally {
                loading.removeLast();
            }
        }
    }

    /** {@code Java.type(name)}: the class, by its binary or dotted name. */
    private static void defineJava(Context context, ScriptableObject scope) {
        Scriptable java = context.newObject(scope);
        ScriptableObject.putProperty(java, "type", new BaseFunction(scope, ScriptableObject.getFunctionPrototype(scope)) {
            @Override
            public Object call(Context cx, Scriptable callScope, Scriptable thisObject, Object[] args) {
                if (args.length != 1) {
                    throw ScriptRuntime.typeError("Java.type expects one class name");
                }
                String name = Context.toString(args[0]);
                Class<?> type = findClass(name);
                if (type == null) {
                    throw ScriptRuntime.typeError("Java class not found: " + name);
                }
                return new NativeJavaClass(scope, type);
            }
        });
        ScriptableObject.putProperty(scope, "Java", java);
    }

    /** Accepts nested classes written with dots ({@code java.util.Map.Entry}) as well as with {@code $}. */
    private static Class<?> findClass(String name) {
        String candidate = name;
        while (true) {
            try {
                return Class.forName(candidate, false, JavaScriptScriptManager.class.getClassLoader());
            } catch (ClassNotFoundException e) {
                int dot = candidate.lastIndexOf('.');
                if (dot < 0) {
                    return null;
                }
                candidate = candidate.substring(0, dot) + '$' + candidate.substring(dot + 1);
            }
        }
    }

    static Object toJava(Object value) {
        if (value == null || value instanceof Undefined || value == Scriptable.NOT_FOUND) {
            return null;
        }
        if (value instanceof Wrapper wrapper) {
            Object host = wrapper.unwrap();
            return host instanceof String || host instanceof Number || host instanceof Boolean
                    ? host : String.valueOf(host);
        }
        if (value instanceof Boolean) {
            return value;
        }
        if (value instanceof Number number) {
            double asDouble = number.doubleValue();
            long asLong = number.longValue();
            return asDouble == (double) asLong ? (Object) asLong : (Object) asDouble;
        }
        if (value instanceof CharSequence) {
            return value.toString();
        }
        return Context.toString(value);
    }

    /** "JavaScript error: ReferenceError: "foo" is not defined. (line 3)". */
    private static String describe(RhinoException e) {
        String message = e.details() == null ? e.getClass().getSimpleName() : e.details().strip();
        String where = e.lineNumber() > 0 ? " (line " + e.lineNumber() + ")" : "";
        return "JavaScript error: " + message + where;
    }

    /** Thrown out of a running script. An {@link Error}, so the script's own {@code catch} cannot swallow it. */
    private static final class Interrupted extends Error {
        private Interrupted(String message) {
            super(message);
        }
    }

    private static final class ScriptContextFactory extends ContextFactory {
        @Override
        protected Context makeContext() {
            Context context = super.makeContext();
            context.setLanguageVersion(Context.VERSION_ES6);
            context.setInterpretedMode(true);
            context.setInstructionObserverThreshold(OBSERVE_EVERY_INSTRUCTIONS);
            context.setMaximumInterpreterStackDepth(MAX_STACK_DEPTH);
            context.setApplicationClassLoader(JavaScriptScriptManager.class.getClassLoader());
            // Strings and numbers returned by Java behave as JavaScript strings and numbers.
            context.getWrapFactory().setJavaPrimitiveWrap(false);
            return context;
        }

        @Override
        protected void observeInstructionCount(Context context, int instructionCount) {
            if (context.getThreadLocal(JOB) instanceof ScriptJob job) {
                if (job.isCancelled()) {
                    throw new Interrupted("cancelled");
                }
                return;
            }
            // A callback running after its script returned: nobody can cancel it, so it gets a time limit.
            long now = System.nanoTime();
            if (!(context.getThreadLocal(DEADLINE) instanceof Long deadline)) {
                context.putThreadLocal(DEADLINE, now + ScriptRunner.SYNC_TIMEOUT_MS * 1_000_000L);
            } else if (now - deadline > 0) {
                throw new Interrupted("JavaScript callback ran for more than " + ScriptRunner.SYNC_TIMEOUT_MS + " ms");
            }
        }
    }
}
