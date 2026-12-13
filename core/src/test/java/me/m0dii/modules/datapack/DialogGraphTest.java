package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DialogGraphTest {
    @Test
    void buttonsListsAndCommandsBecomeEdges() {
        var graph = DialogGraph.build(Map.of(
                "m:main", """
                        {"type":"minecraft:multi_action","title":"Main","actions":[
                          {"label":"Settings","action":{"type":"minecraft:show_dialog","dialog":"m:settings"}},
                          {"label":"Shop","action":{"type":"minecraft:run_command","command":"dialog show @s m:shop"}}],
                         "exit_action":{"label":"Close"}}""",
                "m:settings", """
                        {"type":"minecraft:confirmation","title":"Settings",
                         "yes":{"label":"Back","action":{"type":"minecraft:show_dialog","dialog":"m:main"}},"no":{"label":"No"}}""",
                "m:shop", "{\"type\":\"minecraft:dialog_list\",\"title\":\"Shop\",\"dialogs\":[\"m:swords\",\"m:ghost\"]}",
                "m:swords", "{\"type\":\"minecraft:notice\",\"title\":\"Swords\"}"),
                Map.of(DialogGraph.PAUSE, List.of("m:main")));
        assertTrue(graph.edges().contains(new DialogGraph.Edge("m:main", "m:settings", "Settings")));
        assertTrue(graph.edges().contains(new DialogGraph.Edge("m:main", "m:shop", "Shop (command)")));
        assertTrue(graph.edges().contains(new DialogGraph.Edge("m:settings", "m:main", "Back")));
        assertTrue(graph.edges().contains(new DialogGraph.Edge("m:shop", "m:ghost", "list")));
        assertTrue(graph.edges().contains(new DialogGraph.Edge(DialogGraph.PAUSE, "m:main", "Esc menu")));
        // The Esc menu is the root: the main menu is one step from it, the shop two, the swords three.
        assertEquals(0, graph.node(DialogGraph.PAUSE).layer());
        assertEquals(1, graph.node("m:main").layer());
        assertEquals(2, graph.node("m:shop").layer());
        assertEquals(3, graph.node("m:swords").layer());
        assertFalse(graph.node("m:ghost").exists());
        assertEquals("Settings", graph.node("m:settings").title());
        assertEquals("confirmation", graph.node("m:settings").kind());
    }

    @Test
    void cyclesDoNotLoopForever() {
        var graph = DialogGraph.build(Map.of(
                "m:a", "{\"type\":\"minecraft:notice\",\"action\":{\"label\":\"b\",\"action\":{\"type\":\"minecraft:show_dialog\",\"dialog\":\"m:b\"}}}",
                "m:b", "{\"type\":\"minecraft:notice\",\"action\":{\"label\":\"a\",\"action\":{\"type\":\"minecraft:show_dialog\",\"dialog\":\"m:a\"}}}"), Map.of());
        assertEquals(2, graph.nodes().size());
        assertEquals(2, graph.edges().size());
    }
}
