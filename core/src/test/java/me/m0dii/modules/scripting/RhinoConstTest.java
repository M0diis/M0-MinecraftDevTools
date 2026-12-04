package me.m0dii.modules.scripting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RhinoConstTest {

    private static void assertRewritten(String expected, String source) {
        assertEquals(expected, RhinoConst.toLet(source));
    }

    private static void assertUntouched(String source) {
        assertEquals(source, RhinoConst.toLet(source));
    }

    @Test
    void rewritesDeclarationsWithoutMovingAnything() {
        assertRewritten("let   a = 1;", "const a = 1;");
        assertRewritten("for (let   item of items) {}", "for (const item of items) {}");
        assertRewritten("let   [a, b] = pair; let  {c} = it;", "const [a, b] = pair; const{c} = it;");
        assertRewritten("let   /* why */ a = 1", "const /* why */ a = 1");
        assertRewritten("let  \n  a = 1", "const\n  a = 1");
    }

    @Test
    void leavesTextAlone() {
        assertUntouched("m0.print('const a');");
        assertUntouched("m0.print(\"a \\\" const b\");");
        assertUntouched("m0.print(`const ${x} const y`);");
        assertUntouched("// const a\n/* const b */");
        assertUntouched("text.replace(/const x/g, '')");
        assertUntouched("return /['\"]const a/.test(s)");
    }

    @Test
    void leavesNamesThatOnlyLookLikeTheKeyword() {
        assertUntouched("obj.const = 1; obj?.const;");
        assertUntouched("var o = { const: 1 };");
        assertUntouched("var constant = 1, myconst = 2, $const = 3;");
    }

    @Test
    void rewritesCodeInsideTemplateSubstitutions() {
        assertRewritten("`a ${(() => { let   b = {c: 1}; return b.c; })()} const d`; let   e = 1;",
                "`a ${(() => { const b = {c: 1}; return b.c; })()} const d`; const e = 1;");
    }

    @Test
    void tellsDivisionFromARegularExpression() {
        assertRewritten("x = total / 2; let   a = y / 3;", "x = total / 2; const a = y / 3;");
        assertRewritten("x = (a) / 2; let   b = c[0] / d;", "x = (a) / 2; const b = c[0] / d;");
    }

    @Test
    void survivesUnfinishedInput() {
        assertUntouched("'const a");
        assertUntouched("`const ${");
        assertUntouched("/* const a");
        assertUntouched("const");
    }
}
