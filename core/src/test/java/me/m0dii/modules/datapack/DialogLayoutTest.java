package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DialogLayoutTest {
    private static final DialogLayout.Metrics M = new DialogLayout.Metrics(190, 54, 130, 22, 30);

    /** A menu opening five dialogs that each go back, plus a second root opening one of them: the Showcase shape. */
    private static DialogGraph.Graph showcase() {
        List<DialogGraph.Node> nodes = new ArrayList<>();
        List<DialogGraph.Edge> edges = new ArrayList<>();
        nodes.add(new DialogGraph.Node("#pause", "Esc menu", "entry", true, true, 0, 0));
        nodes.add(new DialogGraph.Node("#quick", "Quick", "entry", true, true, 0, 1));
        nodes.add(new DialogGraph.Node("a:main", "Main", "multi_action", true, false, 1, 0));
        nodes.add(new DialogGraph.Node("a:shop", "Shop", "dialog_list", true, false, 1, 1));
        edges.add(new DialogGraph.Edge("#pause", "a:main", "Esc menu"));
        edges.add(new DialogGraph.Edge("#quick", "a:shop", "quick"));
        edges.add(new DialogGraph.Edge("a:main", "a:shop", "Shop"));
        edges.add(new DialogGraph.Edge("a:shop", "a:main", "Back"));
        for (int i = 0; i < 5; i++) {
            String id = "a:sub" + i;
            nodes.add(new DialogGraph.Node(id, "Sub " + i, "notice", true, false, 2, i));
            edges.add(new DialogGraph.Edge("a:main", id, "Open " + i));
            edges.add(new DialogGraph.Edge(id, "a:main", "Back"));
            edges.add(new DialogGraph.Edge("a:shop", id, "Shop " + i));
        }
        return new DialogGraph.Graph(nodes, edges);
    }

    @Test
    void twoWayLinksAreDrawnAsOneLine() {
        DialogLayout.Result result = DialogLayout.layout(showcase(), DialogLayout.Mode.LAYERED, M, true);
        long mainShop = result.routes().stream().filter(r -> r.lower().equals("a:main") && r.higher().equals("a:shop")).count();
        assertEquals(1, mainShop);
        DialogLayout.Route route = result.routes().stream().filter(r -> r.higher().equals("a:shop") && r.lower().equals("a:main")).findFirst().orElseThrow();
        assertTrue(route.towardHigher() && route.towardLower());
        assertTrue(route.labels().containsAll(List.of("Shop", "Back")));
    }

    @Test
    void boxesNeverOverlap() {
        for (DialogLayout.Mode mode : DialogLayout.Mode.values()) {
            DialogLayout.Result result = DialogLayout.layout(showcase(), mode, M, true);
            List<DialogLayout.Box> boxes = new ArrayList<>(result.boxes().values());
            assertEquals(showcase().nodes().size(), boxes.size());
            for (int i = 0; i < boxes.size(); i++) {
                for (int j = i + 1; j < boxes.size(); j++) {
                    DialogLayout.Box a = boxes.get(i);
                    DialogLayout.Box b = boxes.get(j);
                    boolean apart = a.x() + a.w() <= b.x() || b.x() + b.w() <= a.x() || a.y() + a.h() <= b.y() || b.y() + b.h() <= a.y();
                    assertTrue(apart, mode + ": " + a + " overlaps " + b);
                }
            }
        }
    }

    @Test
    void optimisedOrderCrossesNoMoreThanTheOpeningOrder() {
        int tree = DialogLayout.layout(showcase(), DialogLayout.Mode.TREE, M, true).crossings();
        int layered = DialogLayout.layout(showcase(), DialogLayout.Mode.LAYERED, M, true).crossings();
        assertTrue(layered <= tree, layered + " vs " + tree);
    }

    @Test
    void aSkippedColumnIsRoutedThroughIt() {
        List<DialogGraph.Node> nodes = List.of(
                new DialogGraph.Node("a", "A", "x", true, false, 0, 0),
                new DialogGraph.Node("b", "B", "x", true, false, 1, 0),
                new DialogGraph.Node("c", "C", "x", true, false, 2, 0));
        List<DialogGraph.Edge> edges = List.of(new DialogGraph.Edge("a", "b", "1"), new DialogGraph.Edge("b", "c", "2"), new DialogGraph.Edge("a", "c", "3"));
        DialogLayout.Result result = DialogLayout.layout(new DialogGraph.Graph(nodes, edges), DialogLayout.Mode.LAYERED, M, true);
        DialogLayout.Route skip = result.routes().stream().filter(r -> r.lower().equals("a") && r.higher().equals("c")).findFirst().orElseThrow();
        assertEquals(3, skip.points().size());
        DialogLayout.Box b = result.boxes().get("b");
        double through = skip.points().get(1).y();
        assertTrue(through < b.y() || through > b.y() + b.h(), "the long link must pass beside box B");
    }

    @Test
    void backLinksCanBeLeftOut() {
        DialogLayout.Result without = DialogLayout.layout(showcase(), DialogLayout.Mode.LAYERED, M, false);
        assertTrue(without.routes().stream().noneMatch(r -> r.towardLower() && !r.towardHigher()));
        // Sub dialogs only open from above, so no line to them points back up.
        assertTrue(without.routes().stream().filter(r -> r.higher().startsWith("a:sub")).noneMatch(DialogLayout.Route::towardLower));
    }
}
