package me.m0dii.modules.scripting;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JsModuleSyntaxTest {
    @Test
    void exportsDeclarationsAndKeepsLineCount() {
        String out = JsModuleSyntax.transform("export function add(a, b) { return a + b }\nexport const PI2 = 6.28");
        assertTrue(out.startsWith("function add(a, b) { return a + b }\nconst PI2 = 6.28"));
        assertTrue(out.contains("exports.add = add"));
        assertTrue(out.contains("exports.PI2 = PI2"));
    }

    @Test
    void importsNamedDefaultAndNamespace() {
        String out = JsModuleSyntax.transform("import { a, b as c } from \"./lib\";\nimport def from 'x'\nimport * as ns from \"y\"");
        String[] lines = out.split("\n");
        assertTrue(lines[0].contains("require(\"./lib\")") && lines[0].contains("var a =") && lines[0].contains("var c = __m0import0.b"));
        assertTrue(lines[1].contains("var def = __m0import1[\"default\"]"));
        assertTrue(lines[2].contains("var ns = __m0import2"));
    }

    @Test
    void exportListAndDefault() {
        String out = JsModuleSyntax.transform("function f() {}\nconst g = 1\nexport { f, g as h }\nexport default f");
        assertTrue(out.contains("exports[\"f\"] = f") && out.contains("exports[\"h\"] = g"));
        assertTrue(out.contains("exports[\"default\"] = f"));
    }

    @Test
    void plainScriptsAreUntouched() {
        String source = "let x = 1\nm0.print(x)";
        assertEquals(source, JsModuleSyntax.transform(source));
    }
}
