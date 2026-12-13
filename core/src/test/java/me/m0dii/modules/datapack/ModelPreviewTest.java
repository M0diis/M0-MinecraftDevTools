package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelPreviewTest {
    private static final Map<String, String> FILES = Map.of(
            "minecraft:block/cube", """
                    {"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{
                      "down":{"texture":"#down"},"up":{"texture":"#up"},"north":{"texture":"#north"},
                      "south":{"texture":"#south"},"west":{"texture":"#west"},"east":{"texture":"#east"}}}]}
                    """,
            "minecraft:block/cube_all", """
                    {"parent":"minecraft:block/cube","textures":{"particle":"#all","down":"#all","up":"#all",
                    "north":"#all","east":"#all","south":"#all","west":"#all"}}
                    """,
            "my:block/ruby", """
                    {"parent":"minecraft:block/cube_all","textures":{"all":"my:block/ruby"}}
                    """);

    @Test
    void followsParentsAndResolvesVariables() {
        ModelPreview.Model model = ModelPreview.load("my:block/ruby", FILES::get);
        assertEquals(1, model.elements().size());
        assertTrue(model.problems().isEmpty(), model.problems().toString());
        var faces = model.elements().getFirst().faces();
        assertEquals(6, faces.size());
        assertEquals("my:block/ruby", faces.get(ModelPreview.Face.UP).texture());
    }

    @Test
    void childTexturesWinOverParents() {
        Map<String, String> files = Map.of(
                "a:block/parent", "{\"textures\":{\"all\":\"parent_tex\"},\"elements\":[]}",
                "a:block/child", "{\"parent\":\"a:block/parent\",\"textures\":{\"all\":\"child_tex\"}}");
        assertEquals("child_tex", ModelPreview.load("a:block/child", files::get).textures().get("all"));
    }

    @Test
    void defaultUvFollowsTheBox() {
        assertArrayEquals(new double[]{0, 0, 16, 16}, ModelPreview.defaultUv(ModelPreview.Face.UP,
                new double[]{0, 0, 0}, new double[]{16, 16, 16}));
        assertArrayEquals(new double[]{4, 8, 12, 16}, ModelPreview.defaultUv(ModelPreview.Face.SOUTH,
                new double[]{4, 0, 4}, new double[]{12, 8, 12}));
    }

    @Test
    void missingParentIsReportedNotThrown() {
        ModelPreview.Model model = ModelPreview.load("a:block/none", id -> null);
        assertTrue(model.elements().isEmpty());
        assertEquals(1, model.problems().size());
    }

    @Test
    void generatedItemsAreFlat() {
        Map<String, String> files = Map.of("a:item/x", "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"a:item/x\"}}");
        // item/generated itself is looked up; supply the usual builtin parent.
        Map<String, String> all = new java.util.HashMap<>(files);
        all.put("minecraft:item/generated", "{\"parent\":\"builtin/generated\"}");
        ModelPreview.Model model = ModelPreview.load("a:item/x", all::get);
        assertTrue(model.flat());
        assertEquals("a:item/x", model.textures().get("layer0"));
    }
}
