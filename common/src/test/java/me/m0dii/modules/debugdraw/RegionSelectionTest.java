package me.m0dii.modules.debugdraw;

import me.m0dii.modules.worldedit.RegionCount;
import me.m0dii.modules.worldedit.RegionPoints;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionSelectionTest {
    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }

    private static RegionSelection selection(RegionSelection.Mode mode) {
        RegionSelection selection = new RegionSelection();
        selection.setMode(mode);
        return selection;
    }

    @Test
    void extendGrowsToIncludeEachRightClick() {
        RegionSelection selection = selection(RegionSelection.Mode.EXTEND);
        selection.click(false, at(5, 5, 5));
        selection.click(true, at(8, 5, 5));
        selection.click(true, at(5, 2, 9));
        assertEquals(at(5, 2, 5), selection.min());
        assertEquals(at(8, 5, 9), selection.max());
        selection.click(false, at(0, 0, 0));
        assertEquals(at(0, 0, 0), selection.max());
    }

    @Test
    void roundTypesAreCentredOnTheFirstClick() {
        RegionSelection sphere = selection(RegionSelection.Mode.SPHERE);
        sphere.click(false, at(10, 10, 10));
        sphere.click(true, at(13, 10, 10));
        assertEquals(at(7, 7, 7), sphere.min());
        assertEquals(at(13, 13, 13), sphere.max());

        RegionSelection ellipsoid = selection(RegionSelection.Mode.ELLIPSOID);
        ellipsoid.click(false, at(0, 0, 0));
        ellipsoid.click(true, at(4, 0, 0));
        ellipsoid.click(true, at(0, -2, 1));
        assertEquals(at(-4, -2, -1), ellipsoid.min());
        assertEquals(at(4, 2, 1), ellipsoid.max());

        RegionSelection cylinder = selection(RegionSelection.Mode.CYLINDER);
        cylinder.click(false, at(0, 64, 0));
        cylinder.click(true, at(3, 70, -2));
        assertEquals(at(-3, 64, -2), cylinder.min());
        assertEquals(at(3, 70, 2), cylinder.max());
    }

    @Test
    void aPolygonNeedsThreePointsAndCoversItsInside() {
        RegionSelection polygon = selection(RegionSelection.Mode.POLY);
        polygon.click(false, at(0, 1, 0));
        polygon.click(true, at(4, 1, 0));
        assertNull(polygon.min());
        polygon.click(true, at(0, 3, 4));
        assertEquals(at(0, 1, 0), polygon.min());
        assertEquals(at(4, 3, 4), polygon.max());
        // A right triangle with legs of five blocks has 15 columns, three blocks high.
        assertEquals(45, RegionCount.count(polygon.min(), polygon.max(),
                "POLY:" + RegionPoints.format(polygon.points())));
    }

    @Test
    void aConcavePolygonLeavesItsNotchOut() {
        List<BlockPos> shape = List.of(at(0, 0, 0), at(6, 0, 0), at(6, 0, 6), at(3, 0, 2), at(0, 0, 6));
        assertTrue(RegionPoints.insidePolygon(shape, 1, 1));
        assertTrue(RegionPoints.insidePolygon(shape, 0, 6));
        assertFalse(RegionPoints.insidePolygon(shape, 3, 5));
        assertFalse(RegionPoints.insidePolygon(shape, 7, 1));
    }

    @Test
    void aConvexSolidNeedsVolume() {
        List<BlockPos> flat = List.of(at(0, 0, 0), at(4, 0, 0), at(0, 0, 4), at(4, 0, 4));
        assertTrue(RegionPoints.hull(flat).isEmpty());

        RegionSelection convex = selection(RegionSelection.Mode.CONVEX);
        convex.click(false, at(0, 0, 0));
        convex.click(true, at(4, 0, 0));
        convex.click(true, at(0, 4, 0));
        assertFalse(convex.isComplete());
        convex.click(true, at(0, 0, 4));
        assertTrue(convex.isComplete());
        // The tetrahedron x + y + z <= 4.
        assertEquals(35, RegionCount.count(convex.min(), convex.max(),
                "CONVEX:" + RegionPoints.format(convex.points())));
        assertEquals(6, RegionPoints.hullEdges(convex.points()).size());
    }

    @Test
    void movingKeepsTheTypeAndResizingARoundOneMakesACuboid() {
        RegionSelection sphere = selection(RegionSelection.Mode.SPHERE);
        sphere.click(false, at(0, 0, 0));
        sphere.click(true, at(2, 0, 0));
        assertTrue(sphere.setBounds(at(8, -2, -2), at(12, 2, 2)));
        assertEquals(at(10, 0, 0), sphere.centre());
        assertFalse(sphere.setBounds(at(8, -2, -2), at(20, 2, 2)));
        assertEquals(RegionSelection.Mode.CUBOID, sphere.mode());
        assertEquals(at(20, 2, 2), sphere.max());
    }

    @Test
    void everyTypeSurvivesSaving() {
        for (RegionSelection.Mode mode : RegionSelection.Mode.values()) {
            RegionSelection original = selection(mode);
            original.click(false, at(1, 2, 3));
            original.click(true, at(5, 2, 3));
            original.click(true, at(1, 6, 3));
            original.click(true, at(1, 2, 8));
            RegionSelection copy = new RegionSelection();
            copy.deserialize(original.serialize());
            assertEquals(mode, copy.mode(), mode.id());
            assertEquals(original.min(), copy.min(), mode.id());
            assertEquals(original.max(), copy.max(), mode.id());
            assertEquals(original.points(), copy.points(), mode.id());
        }
    }

    @Test
    void badPointListsAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> RegionPoints.parse("1,2"));
        assertThrows(IllegalArgumentException.class, () -> RegionPoints.parse("1,2,99999999999"));
        assertThrows(IllegalArgumentException.class, () -> RegionPoints.parse("0,0,0;".repeat(65)));
    }

    @Test
    void radiiAreCountedAsWorldEditDoes() {
        assertEquals("4", SelectionOverlay.radius(9));
        assertEquals("3.5", SelectionOverlay.radius(8));
    }
}
