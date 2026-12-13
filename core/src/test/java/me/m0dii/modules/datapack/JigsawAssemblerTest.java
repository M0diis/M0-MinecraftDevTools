package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class JigsawAssemblerTest {
    private static Structure.Jigsaw jig(int x, int y, int z, String name, String target, String pool, String facing) {
        return new Structure.Jigsaw(x, y, z, name, target, pool, "rollable", "minecraft:air", "minecraft:jigsaw[orientation=" + facing + "]");
    }

    /** A 5x1x3 road with an exit on its east end and one on its west end. */
    private static Structure road() {
        return new Structure(new int[]{5, 1, 3}, List.of("minecraft:stone"), List.of(new Structure.Block(0, 0, 1, 0), new Structure.Block(4, 0, 1, 0)),
                List.of(jig(4, 0, 1, "minecraft:road", "minecraft:road", "p:road", "east_up"),
                        jig(0, 0, 1, "minecraft:road", "minecraft:road", "p:road", "west_up")), 0);
    }

    @Test
    void parsesPools() {
        TemplatePool pool = TemplatePool.parse("""
                {"fallback":"minecraft:empty","elements":[
                 {"weight":3,"element":{"element_type":"minecraft:single_pool_element","location":"p:a","projection":"rigid"}},
                 {"weight":1,"element":{"element_type":"minecraft:empty_pool_element"}},
                 {"weight":2,"element":{"element_type":"minecraft:list_pool_element","elements":[{"location":"p:b"},{"location":"p:c"}]}}]}
                """);
        assertEquals(3, pool.entries().size());
        assertEquals("p:a", pool.entries().get(0).location());
        assertFalse(pool.entries().get(1).placesStructure());
        assertEquals(List.of("p:b", "p:c"), pool.entries().get(2).parts());
        assertEquals(6, pool.totalWeight());
    }

    @Test
    void roadsChainAndDoNotOverlap() {
        TemplatePool pool = TemplatePool.parse("{\"elements\":[{\"weight\":1,\"element\":{\"location\":\"p:road\"}}]}");
        JigsawAssembler assembler = new JigsawAssembler(id -> pool, id -> road());
        for (long seed = 0; seed < 20; seed++) {
            JigsawAssembler.Result result = assembler.assemble("p:road", 4, 80, seed);
            assertEquals(9, result.pieces().size(), "start plus two arms of four, seed " + seed);
            for (int a = 0; a < result.pieces().size(); a++) {
                for (int b = a + 1; b < result.pieces().size(); b++) {
                    JigsawAssembler.Piece p = result.pieces().get(b);
                    assertFalse(result.pieces().get(a).overlaps(p.x(), p.y(), p.z(), p.sizeX(), p.sizeY(), p.sizeZ()), "overlap, seed " + seed);
                }
            }
        }
    }

    @Test
    void mismatchedTargetsDoNotConnect() {
        Structure start = new Structure(new int[]{3, 1, 3}, List.of("minecraft:stone"), List.of(), List.of(jig(2, 0, 1, "minecraft:a", "minecraft:wanted", "p:other", "east_up")), 0);
        Structure other = new Structure(new int[]{3, 1, 3}, List.of("minecraft:stone"), List.of(), List.of(jig(0, 0, 1, "minecraft:unwanted", "minecraft:a", "minecraft:empty", "west_up")), 0);
        Map<String, TemplatePool> pools = Map.of("p:start", TemplatePool.parse("{\"elements\":[{\"element\":{\"location\":\"p:s\"}}]}"),
                "p:other", TemplatePool.parse("{\"elements\":[{\"element\":{\"location\":\"p:o\"}}]}"));
        JigsawAssembler assembler = new JigsawAssembler(pools::get, id -> id.equals("p:s") ? start : other);
        assertEquals(1, assembler.assemble("p:start", 5, 80, 1).pieces().size());
    }

    @Test
    void turningMovesBlocksAndFacing() {
        assertArrayEquals(new int[]{2, 0}, JigsawAssembler.turnedPosition(0, 0, new int[]{3, 1, 3}, 1));
        assertEquals("east", JigsawAssembler.turnClockwise("north"));
        assertEquals("north", JigsawAssembler.turnClockwise("west"));
    }

    @Test
    void sceneHidesCoveredCubes() {
        List<IsoScene.Voxel> cube = new java.util.ArrayList<>();
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 3; z++) {
                    cube.add(new IsoScene.Voxel(x, y, z, 0x808080));
                }
            }
        }
        IsoScene.Picture picture = IsoScene.render(cube, 0, 8);
        assertEquals(19, picture.voxels());
    }

    @Test
    void colormapReadsTheCorner() {
        BufferedImage map = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        map.setRGB(0, 0, 0x112233);
        map.setRGB(255, 255, 0x445566);
        assertEquals(0x445566, Colormap.lookup(map, 0.0, 0.0));
        assertEquals(0x112233, Colormap.lookup(map, 1.0, 1.0));
    }

    @Test
    void missingReferencesAreFound() {
        var problems = AssetCheck.model("""
                {"parent":"my:block/nope","textures":{"all":"my:block/ghost","side":"#all"}}
                """, id -> false, id -> false);
        assertEquals(2, problems.size());
        assertEquals(1, AssetCheck.modelReferences("{\"variants\":{\"\":{\"model\":\"my:block/ruby\"}}}", id -> false).size());
        assertEquals(0, AssetCheck.modelReferences("{\"variants\":{\"\":{\"model\":\"my:block/ruby\"}}}", id -> true).size());
        assertEquals(1, AssetCheck.model("{\"elements\":[{\"faces\":{\"up\":{\"texture\":\"#top\"}}}]}", id -> true, id -> true).size());
    }
}
