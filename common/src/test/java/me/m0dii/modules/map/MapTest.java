package me.m0dii.modules.map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MapTest {

    @Test
    void northUpMapPutsEastOnTheRight() {
        double[] screen = MapMath.worldToScreen(10, -5, 180, 2);
        assertArrayEquals(new double[]{20, -10}, screen, 1e-9);
    }

    @Test
    void rotatingMapPutsTheViewDirectionUp() {
        // Yaw -90 looks east (+X).
        double[] screen = MapMath.worldToScreen(8, 0, -90, 1);
        assertArrayEquals(new double[]{0, -8}, screen, 1e-9);
    }

    @Test
    void screenToWorldInvertsWorldToScreen() {
        for (double yaw : new double[]{0, 37, 180, -135}) {
            double[] screen = MapMath.worldToScreen(13, -27, yaw, 4);
            assertArrayEquals(new double[]{13, -27}, MapMath.screenToWorld(screen[0], screen[1], yaw, 4), 1e-9);
        }
    }

    @Test
    void markersOutsideStayOnTheEdge() {
        assertArrayEquals(new double[]{30, 40}, MapShape.CIRCLE.clamp(60, 80, 50), 1e-9);
        assertArrayEquals(new double[]{50, 25}, MapShape.SQUARE.clamp(100, 50, 50), 1e-9);
        assertArrayEquals(new double[]{3, 4}, MapShape.CIRCLE.clamp(3, 4, 50), 1e-9);
    }

    @Test
    void everyShapeFitsItsSquareAndScalesWithDistance() {
        for (MapShape shape : MapShape.values()) {
            assertEquals(0.0, shape.distance(0, 0), 1e-9, shape.name());
            for (int degrees = 0; degrees < 360; degrees += 5) {
                double x = Math.cos(Math.toRadians(degrees));
                double y = Math.sin(Math.toRadians(degrees));
                double[] edge = shape.clamp(x * 10, y * 10, 1);
                assertEquals(1.0, shape.distance(edge[0], edge[1]), 1e-9, shape.name());
                assertTrue(Math.abs(edge[0]) <= 1 + 1e-9 && Math.abs(edge[1]) <= 1 + 1e-9, shape.name());
                assertEquals(2 * shape.distance(x, y), shape.distance(2 * x, 2 * y), 1e-9, shape.name());
            }
        }
    }

    @Test
    void slopesAreShaded() {
        assertEquals(1.0, MapMath.slopeShade(64, 64));
        assertTrue(MapMath.slopeShade(66, 64) > 1.0);
        assertTrue(MapMath.slopeShade(62, 64) < 1.0);
    }

    @Test
    void folderNamesAreSafeAndDistinct() {
        assertTrue(MapMath.worldFolder("mp:host:25565").matches("[A-Za-z0-9._-]+"));
        assertNotEquals(MapMath.worldFolder("mp:a/b"), MapMath.worldFolder("mp:a_b"));
        assertEquals("mymod:deep/dark", MapMath.dimensionFromFolder(MapMath.dimensionFolder("mymod:deep/dark")));
    }

    @Test
    void regionsHandleNegativeCoordinates() {
        MapRegion region = new MapRegion(-1, -1);
        region.set(-1, -256, 0xFF112233, 0, -60);
        assertEquals(0xFF112233, region.color(-1, -256));
        assertEquals(0xFF112233, region.textureColor(-1, -256), "map colour stands in for a missing texture colour");
        assertEquals(-60, region.height(-1, -256));
        assertTrue(region.isDirty());
        int revision = region.revision();
        region.set(-1, -256, 0xFF112233, 0, -60);
        assertEquals(revision, region.revision(), "writing the same value is not a change");
    }

    @Test
    void regionsSurviveSavingAndLoading(@TempDir Path folder) {
        MapStorage storage = new MapStorage(folder);
        MapStorage.Key key = new MapStorage.Key("mp:example", "minecraft:overworld", false);
        MapRegion region = storage.region(key, 2, -3);
        storage.flush();
        storage.applyLoaded();
        assertTrue(region.isReady());
        region.set(600, -700, 0xFFABCDEF, 0xFF010203, 80);
        MapDetail detail = storage.detail(key, 2, -3);
        storage.flush();
        storage.applyLoaded();
        MapDetail.Column column = new MapDetail.Column("minecraft:sand", 0x3F76E4, "minecraft:lily_pad", 0x208030, 3);
        detail.set(600, -700, column);
        storage.unloadAll();
        storage.flush();

        MapRegion loaded = storage.region(key, 2, -3);
        assertNotSame(region, loaded);
        storage.flush();
        storage.applyLoaded();
        assertEquals(0xFFABCDEF, loaded.color(600, -700));
        assertEquals(80, loaded.height(600, -700));
        assertEquals(0xFF010203, loaded.textureColor(600, -700));
        MapDetail loadedDetail = storage.detail(key, 2, -3);
        storage.flush();
        storage.applyLoaded();
        MapDetail.Column read = loadedDetail.column(600, -700);
        assertEquals("minecraft:sand", read.ground());
        assertEquals("minecraft:lily_pad", read.top());
        assertEquals(3, read.waterDepth());
        assertEquals(MapDetail.unpackTint(MapDetail.packTint(0x3F76E4)), read.tint());
        assertEquals(List.of("minecraft:overworld"), storage.dimensions("mp:example"));
    }

    @Test
    void tintsKeepWhiteExactlyAndStayClose() {
        assertEquals(MapDetail.NO_TINT, MapDetail.unpackTint(MapDetail.packTint(MapDetail.NO_TINT)));
        int tint = MapDetail.unpackTint(MapDetail.packTint(0x79C05A));
        assertTrue(Math.abs((tint >> 16) - 0x79) < 9 && Math.abs((tint & 0xFF) - 0x5A) < 9);
    }

    @Test
    void detailRevisionsFollowOnlyTheirOwnArea() {
        MapDetail detail = new MapDetail(0, 0);
        int here = detail.revision(0, 0, 16);
        int there = detail.revision(32, 32, 32);
        detail.set(3, 3, new MapDetail.Column("minecraft:stone", MapDetail.NO_TINT, "", MapDetail.NO_TINT, 0));
        assertNotEquals(here, detail.revision(0, 0, 16));
        assertEquals(there, detail.revision(32, 32, 32));
    }

    @Test
    void tintingAndShadows() {
        assertEquals(0xFF804020, MapMath.multiply(0xFF804020, 0xFFFFFF));
        assertEquals(0xFF400000, MapMath.multiply(0xFF808080, 0x800000));
        assertEquals(0xFF112233, MapMath.over(0xFF112233, 0x00FFFFFF));
        assertEquals(1.0, MapMath.edgeShadow(0, 0, 16));
        assertEquals(1.0, MapMath.edgeShadow(3, 8, 16));
        assertTrue(MapMath.edgeShadow(3, 0, 16) < MapMath.edgeShadow(1, 0, 16));
    }

    @Test
    void damagedRegionFilesLoadAsEmpty(@TempDir Path folder) throws IOException {
        MapStorage storage = new MapStorage(folder);
        MapStorage.Key key = new MapStorage.Key("mp:example", "minecraft:overworld", true);
        Path file = storage.regionFile(key, 0, 0);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "not a map");
        MapRegion region = storage.region(key, 0, 0);
        storage.flush();
        storage.applyLoaded();
        assertTrue(region.isReady());
        assertEquals(0, region.color(0, 0));
    }
}
