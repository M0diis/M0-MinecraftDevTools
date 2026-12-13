package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.beans.PropertyChangeListener;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The editor area: tabbed panes that can be split side by side or one above the other, any number of times. Tabs
 * move between panes; an empty pane folds away. New files open in the pane you last used.
 */
final class EditorPanes extends JPanel {
    private final List<JTabbedPane> panes = new ArrayList<>();
    private final Consumer<Component> closer;
    private final Runnable changed;
    private JTabbedPane active;
    private final PropertyChangeListener focusWatcher = this::focusMoved;

    private void focusMoved(java.beans.PropertyChangeEvent e) {
        Component owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().getPermanentFocusOwner();
        for (JTabbedPane pane : panes) {
            if (owner != null && SwingUtilities.isDescendingFrom(owner, pane)) {
                if (active != pane) {
                    active = pane;
                    changed.run();
                }
                return;
            }
        }
    }

    /**
     * @param closer asked to close a tab (it may ask about unsaved changes, then call {@link #remove})
     * @param changed called when the selected tab or the active pane changes
     */
    EditorPanes(Consumer<Component> closer, Runnable changed) {
        super(new BorderLayout());
        this.closer = closer;
        this.changed = changed;
        active = newPane();
        add(active, BorderLayout.CENTER);
    }

    @Override
    public void addNotify() {
        super.addNotify();
        KeyboardFocusManager.getCurrentKeyboardFocusManager().addPropertyChangeListener("permanentFocusOwner", focusWatcher);
    }

    @Override
    public void removeNotify() {
        KeyboardFocusManager.getCurrentKeyboardFocusManager().removePropertyChangeListener("permanentFocusOwner", focusWatcher);
        super.removeNotify();
    }

    private JTabbedPane newPane() {
        JTabbedPane pane = new JTabbedPane(JTabbedPane.TOP, JTabbedPane.SCROLL_TAB_LAYOUT);
        pane.putClientProperty("JTabbedPane.tabClosable", true);
        pane.putClientProperty("JTabbedPane.tabCloseCallback", (java.util.function.BiConsumer<JTabbedPane, Integer>) (p, index) ->
                closer.accept(p.getComponentAt(index)));
        pane.addChangeListener(e -> changed.run());
        pane.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                active = pane;
                popup(e);
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                popup(e);
            }

            private void popup(MouseEvent e) {
                int index = pane.indexAtLocation(e.getX(), e.getY());
                if (!e.isPopupTrigger() || index < 0) {
                    return;
                }
                Component tab = pane.getComponentAt(index);
                JPopupMenu menu = new JPopupMenu();
                item(menu, "Split Right", () -> split(tab, JSplitPane.HORIZONTAL_SPLIT));
                item(menu, "Split Down", () -> split(tab, JSplitPane.VERTICAL_SPLIT));
                if (panes.size() > 1) {
                    item(menu, "Move to Next Pane", () -> moveToNext(tab));
                }
                menu.addSeparator();
                item(menu, "Close", () -> closer.accept(tab));
                menu.show(pane, e.getX(), e.getY());
            }
        });
        MouseAdapter drag = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                int index = pane.indexAtLocation(e.getX(), e.getY());
                if (SwingUtilities.isLeftMouseButton(e) && index >= 0) {
                    dragTab = pane.getComponentAt(index);
                    dragSource = pane;
                    pressPoint = e.getPoint();
                    dragging = false;
                } else {
                    dragTab = null;
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (dragTab == null || dragSource != pane) {
                    return;
                }
                if (!dragging && pressPoint.distance(e.getPoint()) > 10) {
                    dragging = true;
                    pane.setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                }
                if (dragging) {
                    track(e);
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (dragging && dragSource == pane) {
                    track(e);
                    drop();
                }
                pane.setCursor(Cursor.getDefaultCursor());
                overlay.setVisible(false);
                dragTab = null;
                dragging = false;
                hoverPane = null;
            }
        };
        pane.addMouseListener(drag);
        pane.addMouseMotionListener(drag);
        panes.add(pane);
        return pane;
    }

    // ---- dragging a tab to split ----

    private enum Zone {
        CENTER, LEFT, RIGHT, TOP, BOTTOM
    }

    private Component dragTab;
    private JTabbedPane dragSource;
    private Point pressPoint = new Point();
    private boolean dragging;
    private JTabbedPane hoverPane;
    private Zone hoverZone = Zone.CENTER;
    private final DropOverlay overlay = new DropOverlay();

    /** Finds which pane and which part of it the pointer is over and shows what dropping there would do. */
    private void track(MouseEvent e) {
        JRootPane root = SwingUtilities.getRootPane(this);
        if (root == null) {
            return;
        }
        if (root.getGlassPane() != overlay) {
            root.setGlassPane(overlay);
        }
        hoverPane = null;
        for (JTabbedPane candidate : panes) {
            Point at = SwingUtilities.convertPoint(e.getComponent(), e.getPoint(), candidate);
            if (candidate.contains(at) && candidate.isShowing()) {
                int w = candidate.getWidth();
                int h = candidate.getHeight();
                double left = at.x / (double) w;
                double right = 1 - left;
                double top = at.y / (double) h;
                double bottom = 1 - top;
                double edge = Math.min(Math.min(left, right), Math.min(top, bottom));
                Zone zone = edge > 0.28 ? Zone.CENTER
                        : edge == left ? Zone.LEFT : edge == right ? Zone.RIGHT : edge == top ? Zone.TOP : Zone.BOTTOM;
                boolean pointless = candidate == dragSource && (zone == Zone.CENTER || dragSource.getTabCount() < 2);
                if (!pointless) {
                    hoverPane = candidate;
                    hoverZone = zone;
                    Rectangle area = switch (zone) {
                        case LEFT -> new Rectangle(0, 0, w / 2, h);
                        case RIGHT -> new Rectangle(w / 2, 0, w - w / 2, h);
                        case TOP -> new Rectangle(0, 0, w, h / 2);
                        case BOTTOM -> new Rectangle(0, h / 2, w, h - h / 2);
                        case CENTER -> new Rectangle(0, 0, w, h);
                    };
                    overlay.show(SwingUtilities.convertRectangle(candidate, area, overlay), zone == Zone.CENTER ? "Move here" : "Split " + zone.name().toLowerCase(java.util.Locale.ROOT));
                }
                break;
            }
        }
        if (hoverPane == null) {
            overlay.show(null, null);
        }
    }

    /** For the self test: does what dropping the selected tab on the edge of the only pane would do. */
    boolean dropSelectedOnEdge(String zone) {
        Component tab = active.getSelectedComponent();
        if (tab == null) {
            return false;
        }
        dragTab = tab;
        dragSource = active;
        hoverPane = active;
        hoverZone = Zone.valueOf(zone);
        drop();
        dragTab = null;
        return true;
    }

    private void drop() {
        if (hoverPane == null || dragTab == null) {
            return;
        }
        JTabbedPane target = hoverPane;
        Component tab = dragTab;
        JTabbedPane source = dragSource;
        switch (hoverZone) {
            case CENTER -> {
                if (target != source) {
                    move(tab, source, target);
                    fold(source);
                }
            }
            case LEFT -> splitAt(target, tab, JSplitPane.HORIZONTAL_SPLIT, true);
            case RIGHT -> splitAt(target, tab, JSplitPane.HORIZONTAL_SPLIT, false);
            case TOP -> splitAt(target, tab, JSplitPane.VERTICAL_SPLIT, true);
            case BOTTOM -> splitAt(target, tab, JSplitPane.VERTICAL_SPLIT, false);
        }
    }

    /** Drawn over the window while a tab is dragged: a tinted rectangle where the tab would land. */
    private static final class DropOverlay extends JComponent {
        private Rectangle area;
        private String label;

        DropOverlay() {
            setOpaque(false);
        }

        void show(Rectangle area, String label) {
            this.area = area;
            this.label = label;
            setVisible(true);
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (area == null) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color accent = UIManager.getColor("Component.accentColor") != null ? UIManager.getColor("Component.accentColor") : new Color(0x4C9BE8);
            g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 70));
            g2.fillRect(area.x, area.y, area.width, area.height);
            g2.setColor(accent);
            g2.setStroke(new BasicStroke(2f));
            g2.drawRect(area.x + 1, area.y + 1, area.width - 3, area.height - 3);
            if (label != null) {
                g2.setFont(g2.getFont().deriveFont(Font.BOLD, 13f));
                FontMetrics fm = g2.getFontMetrics();
                int w = fm.stringWidth(label) + 20;
                int x = area.x + (area.width - w) / 2;
                int y = area.y + area.height / 2 - 12;
                g2.setColor(new Color(0, 0, 0, 170));
                g2.fillRoundRect(x, y, w, 24, 10, 10);
                g2.setColor(Color.WHITE);
                g2.drawString(label, x + 10, y + 16);
            }
            g2.dispose();
        }
    }

    private static void item(JPopupMenu menu, String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    // ---- what the window asks of its tabs ----

    void addTab(String title, Icon icon, Component component) {
        active.addTab(title, icon, component);
    }

    void setSelectedComponent(Component component) {
        JTabbedPane pane = paneOf(component);
        if (pane != null) {
            active = pane;
            pane.setSelectedComponent(component);
        }
    }

    Component getSelectedComponent() {
        return active.getSelectedComponent();
    }

    void setTitle(Component component, String title) {
        JTabbedPane pane = paneOf(component);
        if (pane != null) {
            pane.setTitleAt(pane.indexOfComponent(component), title);
        }
    }

    int getTabCount() {
        return panes.stream().mapToInt(JTabbedPane::getTabCount).sum();
    }

    /** Every open tab, in pane order. */
    List<Component> components() {
        List<Component> all = new ArrayList<>();
        for (JTabbedPane pane : List.copyOf(panes)) {
            for (int i = 0; i < pane.getTabCount(); i++) {
                all.add(pane.getComponentAt(i));
            }
        }
        return all;
    }

    void removeTab(Component component) {
        JTabbedPane pane = paneOf(component);
        if (pane != null) {
            pane.remove(component);
            fold(pane);
        }
    }

    /** Selects the next or previous tab of the active pane, wrapping around. */
    void cycle(int by) {
        int count = active.getTabCount();
        if (count > 0) {
            active.setSelectedIndex(Math.floorMod(active.getSelectedIndex() + by, count));
        }
    }

    int paneCount() {
        return panes.size();
    }

    private JTabbedPane paneOf(Component component) {
        for (JTabbedPane pane : panes) {
            if (pane.indexOfComponent(component) >= 0) {
                return pane;
            }
        }
        return null;
    }

    // ---- splitting ----

    /** Moves the selected tab of the active pane into a new pane beside or below it; false when there is nothing to split. */
    boolean splitSelected(int orientation) {
        Component tab = active.getSelectedComponent();
        return tab != null && split(tab, orientation);
    }

    boolean moveSelectedToNext() {
        Component tab = active.getSelectedComponent();
        if (tab == null || panes.size() < 2) {
            return false;
        }
        moveToNext(tab);
        return true;
    }

    private boolean split(Component tab, int orientation) {
        JTabbedPane source = paneOf(tab);
        if (source == null || source.getTabCount() < 2) {
            return false;
        }
        splitAt(source, tab, orientation, false);
        return true;
    }

    /** Puts {@code target} and a new pane holding {@code tab} side by side (or one above the other). */
    private void splitAt(JTabbedPane target, Component tab, int orientation, boolean newFirst) {
        JTabbedPane source = paneOf(tab);
        if (source == null || (target == source && source.getTabCount() < 2)) {
            return;
        }
        JTabbedPane created = newPane();
        JSplitPane split = new JSplitPane(orientation, null, null);
        split.setResizeWeight(0.5);
        split.setBorder(null);
        Container parent = target.getParent();
        if (parent instanceof JSplitPane outer) {
            boolean left = outer.getLeftComponent() == target;
            int divider = outer.getDividerLocation();
            if (left) {
                outer.setLeftComponent(split);
            } else {
                outer.setRightComponent(split);
            }
            outer.setDividerLocation(divider);
        } else {
            remove(target);
            add(split, BorderLayout.CENTER);
        }
        split.setLeftComponent(newFirst ? created : target);
        split.setRightComponent(newFirst ? target : created);
        move(tab, source, created);
        fold(source);
        revalidate();
        SwingUtilities.invokeLater(() -> split.setDividerLocation(0.5));
    }

    private void moveToNext(Component tab) {
        JTabbedPane source = paneOf(tab);
        if (source == null || panes.size() < 2) {
            return;
        }
        JTabbedPane target = panes.get((panes.indexOf(source) + 1) % panes.size());
        move(tab, source, target);
        fold(source);
    }

    private void move(Component tab, JTabbedPane from, JTabbedPane to) {
        int index = from.indexOfComponent(tab);
        String title = from.getTitleAt(index);
        Icon icon = from.getIconAt(index);
        from.remove(index);
        to.addTab(title, icon, tab);
        to.setSelectedComponent(tab);
        active = to;
        changed.run();
    }

    /** Removes an empty pane and lets its neighbour take the room. */
    private void fold(JTabbedPane pane) {
        if (pane.getTabCount() > 0 || panes.size() < 2) {
            return;
        }
        Container parent = pane.getParent();
        if (!(parent instanceof JSplitPane split)) {
            return;
        }
        Component sibling = split.getLeftComponent() == pane ? split.getRightComponent() : split.getLeftComponent();
        Container grand = split.getParent();
        split.removeAll();
        if (grand instanceof JSplitPane outer) {
            boolean left = outer.getLeftComponent() == split;
            int divider = outer.getDividerLocation();
            if (left) {
                outer.setLeftComponent(sibling);
            } else {
                outer.setRightComponent(sibling);
            }
            outer.setDividerLocation(divider);
        } else {
            remove(split);
            add(sibling, BorderLayout.CENTER);
        }
        panes.remove(pane);
        if (active == pane) {
            active = firstPane(sibling);
        }
        revalidate();
        repaint();
        changed.run();
    }

    private JTabbedPane firstPane(Component component) {
        if (component instanceof JTabbedPane pane) {
            return pane;
        }
        if (component instanceof JSplitPane split) {
            return firstPane(split.getLeftComponent());
        }
        return panes.getFirst();
    }
}
