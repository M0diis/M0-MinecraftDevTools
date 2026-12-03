package me.m0dii.modules.worldedit;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class WorldEditExpressionTest {
    @Test
    void arithmeticAndPrecedence() {
        assertEquals(14, WorldEditExpression.evaluate("2 + 3 * 4"), 1e-9);
        assertEquals(20, WorldEditExpression.evaluate("(2 + 3) * 4"), 1e-9);
        assertEquals(512, WorldEditExpression.evaluate("2 ^ 3 ^ 2"), 1e-9);
    }

    @Test
    void functionsConstantsAndTernary() {
        assertEquals(1, WorldEditExpression.evaluate("sin(pi / 2)"), 1e-9);
        assertEquals(5, WorldEditExpression.evaluate("hypot(3, 4)"), 1e-9);
        assertEquals(7, WorldEditExpression.evaluate("1 < 2 ? 7 : 9"), 1e-9);
        assertEquals(3, WorldEditExpression.evaluate("clamp(10, 0, 3)"), 1e-9);
    }

    @Test
    void variablesAndAssignment() {
        WorldEditExpression e = WorldEditExpression.compile("y += x * 2; y", List.of("x", "y"));
        e.set("x", 4);
        e.set("y", 1);
        assertEquals(9, e.eval(), 1e-9);
        assertEquals(9, e.get("y"), 1e-9);
    }

    @Test
    void sphereGenerator() {
        WorldEditExpression e = WorldEditExpression.compile("x*x + y*y + z*z < 1", List.of("x", "y", "z"));
        e.set("x", 0.5);
        e.set("y", 0.5);
        e.set("z", 0.5);
        assertEquals(1, e.eval(), 1e-9);
        e.set("x", 1);
        assertEquals(0, e.eval(), 1e-9);
    }

    @Test
    void badInputIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> WorldEditExpression.evaluate("2 +"));
        assertThrows(IllegalArgumentException.class, () -> WorldEditExpression.evaluate("foo(1)"));
        assertThrows(IllegalArgumentException.class, () -> WorldEditExpression.evaluate("q + 1"));
        assertThrows(IllegalArgumentException.class, () -> WorldEditExpression.evaluate("sin(1, 2)"));
    }

    @Test
    void tokensKeepBracketedBlocksTogether() {
        assertEquals(List.of("-h", "oak_stairs[facing=north, half=top]", "5"),
                WorldEditOps.tokens("-h oak_stairs[facing=north, half=top] 5"));
    }

    @Test
    void symmetryParsing() {
        WorldEditOps.Symmetry s = WorldEditOps.Symmetry.parse("x:10,z:-4,r:4:2:6");
        assertEquals(10, s.mirrorX);
        assertEquals(-4, s.mirrorZ);
        assertEquals(4, s.radial);
        assertEquals(false, WorldEditOps.Symmetry.NONE.active());
    }
}
