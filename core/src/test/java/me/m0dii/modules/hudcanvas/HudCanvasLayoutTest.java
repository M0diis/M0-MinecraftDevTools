package me.m0dii.modules.hudcanvas;

import me.m0dii.modules.hudcanvas.HudCanvasDataHandler.HudCanvasElement;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HudCanvasLayoutTest {
    private static HudCanvasElement at(HudCanvasElement.Anchor anchor, int x, int y) {
        HudCanvasElement e = new HudCanvasElement();
        e.anchor = anchor;
        e.x = x;
        e.y = y;
        return e;
    }

    @Test
    void leftAnchorsUseTheOffsetAndStayOnScreen() {
        assertEquals(10, HudCanvasLayout.resolvePanelX(at(HudCanvasElement.Anchor.TOP_LEFT, 10, 0), 50, 200));
        assertEquals(150, HudCanvasLayout.resolvePanelX(at(HudCanvasElement.Anchor.TOP_LEFT, 500, 0), 50, 200));
    }

    @Test
    void rightAnchorsCountFromTheRightEdge() {
        assertEquals(140, HudCanvasLayout.resolvePanelX(at(HudCanvasElement.Anchor.TOP_RIGHT, 10, 0), 50, 200));
    }

    @Test
    void centerAnchorsStartInTheMiddle() {
        assertEquals(75, HudCanvasLayout.resolvePanelX(at(HudCanvasElement.Anchor.TOP_CENTER, 0, 0), 50, 200));
        assertEquals(85, HudCanvasLayout.resolvePanelX(at(HudCanvasElement.Anchor.TOP_CENTER, 10, 0), 50, 200));
    }

    @Test
    void verticalAnchorsMirrorTheHorizontalOnes() {
        assertEquals(5, HudCanvasLayout.resolvePanelY(at(HudCanvasElement.Anchor.TOP_LEFT, 0, 5), 20, 100));
        assertEquals(75, HudCanvasLayout.resolvePanelY(at(HudCanvasElement.Anchor.BOTTOM_LEFT, 0, 5), 20, 100));
        assertEquals(40, HudCanvasLayout.resolvePanelY(at(HudCanvasElement.Anchor.MIDDLE_LEFT, 0, 0), 20, 100));
    }

    @Test
    void textIsAlignedInsideThePanel() {
        HudCanvasElement e = new HudCanvasElement();
        e.verticalAlign = HudCanvasElement.VerticalAlign.TOP;
        assertEquals(0, HudCanvasLayout.alignedTextY(e, 40, 10));
        e.verticalAlign = HudCanvasElement.VerticalAlign.CENTER;
        assertEquals(15, HudCanvasLayout.alignedTextY(e, 40, 10));
        e.verticalAlign = HudCanvasElement.VerticalAlign.BOTTOM;
        assertEquals(30, HudCanvasLayout.alignedTextY(e, 40, 10));
        assertEquals(0, HudCanvasLayout.alignedTextY(e, 5, 10));
    }
}
