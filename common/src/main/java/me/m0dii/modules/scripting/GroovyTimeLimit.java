package me.m0dii.modules.scripting;

import org.codehaus.groovy.ast.ClassHelper;
import org.codehaus.groovy.ast.ClassNode;
import org.codehaus.groovy.ast.ClassCodeVisitorSupport;
import org.codehaus.groovy.ast.MethodNode;
import org.codehaus.groovy.ast.expr.ArgumentListExpression;
import org.codehaus.groovy.ast.expr.ClosureExpression;
import org.codehaus.groovy.ast.expr.StaticMethodCallExpression;
import org.codehaus.groovy.ast.stmt.BlockStatement;
import org.codehaus.groovy.ast.stmt.DoWhileStatement;
import org.codehaus.groovy.ast.stmt.ExpressionStatement;
import org.codehaus.groovy.ast.stmt.ForStatement;
import org.codehaus.groovy.ast.stmt.Statement;
import org.codehaus.groovy.ast.stmt.WhileStatement;
import org.codehaus.groovy.classgen.GeneratorContext;
import org.codehaus.groovy.control.CompilePhase;
import org.codehaus.groovy.control.SourceUnit;
import org.codehaus.groovy.control.customizers.CompilationCustomizer;

/**
 * The time limit of Groovy code. Groovy's own {@code TimedInterrupt} counts from when the script object was made, so a
 * function handed to {@code m0.every} or {@code m0.on} would fail once the script is a few seconds old. Here a running
 * script asks its {@link ScriptJob}, and each call of a hook gets a limit of its own.
 */
public final class GroovyTimeLimit {
    private static final ThreadLocal<Long> DEADLINE = new ThreadLocal<>();

    private GroovyTimeLimit() {
    }

    /** Called by the compiled scripts at the start of every loop round, closure and method. */
    public static void check() {
        ScriptJob job = ScriptJob.current();
        if (job != null) {
            job.checkCancelled();
            return;
        }
        Long deadline = DEADLINE.get();
        if (deadline != null && System.nanoTime() - deadline > 0) {
            throw new ScriptExecutionException("Groovy callback ran for too long and was stopped");
        }
    }

    /** Runs a callback of a script that has already returned; a callback inside another keeps the outer limit. */
    static void limited(Runnable callback) {
        limited(callback, ScriptRunner.SYNC_TIMEOUT_MS);
    }

    static void limited(Runnable callback, long limitMs) {
        if (DEADLINE.get() != null) {
            callback.run();
            return;
        }
        DEADLINE.set(System.nanoTime() + limitMs * 1_000_000L);
        try {
            callback.run();
        } finally {
            DEADLINE.remove();
        }
    }

    static final class Customizer extends CompilationCustomizer {
        private static final ClassNode LIMIT = ClassHelper.make(GroovyTimeLimit.class);

        Customizer() {
            super(CompilePhase.CANONICALIZATION);
        }

        @Override
        public void call(SourceUnit source, GeneratorContext context, ClassNode node) {
            new ClassCodeVisitorSupport() {
                @Override
                protected SourceUnit getSourceUnit() {
                    return source;
                }

                @Override
                public void visitMethod(MethodNode method) {
                    super.visitMethod(method);
                    if (method.getCode() != null && !method.isAbstract() && !method.isSynthetic()) {
                        method.setCode(checked(method.getCode()));
                    }
                }

                @Override
                public void visitClosureExpression(ClosureExpression closure) {
                    super.visitClosureExpression(closure);
                    closure.setCode(checked(closure.getCode()));
                }

                @Override
                public void visitForLoop(ForStatement loop) {
                    super.visitForLoop(loop);
                    loop.setLoopBlock(checked(loop.getLoopBlock()));
                }

                @Override
                public void visitWhileLoop(WhileStatement loop) {
                    super.visitWhileLoop(loop);
                    loop.setLoopBlock(checked(loop.getLoopBlock()));
                }

                @Override
                public void visitDoWhileLoop(DoWhileStatement loop) {
                    super.visitDoWhileLoop(loop);
                    loop.setLoopBlock(checked(loop.getLoopBlock()));
                }
            }.visitClass(node);
        }

        private static Statement checked(Statement body) {
            BlockStatement block = new BlockStatement();
            block.addStatement(new ExpressionStatement(new StaticMethodCallExpression(LIMIT, "check", ArgumentListExpression.EMPTY_ARGUMENTS)));
            block.addStatement(body);
            return block;
        }
    }
}
