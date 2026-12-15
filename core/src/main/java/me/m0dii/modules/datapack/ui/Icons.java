package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** Small line icons drawn with Java2D, so they follow the theme's colours and stay sharp at any scale. */
final class Icons {
    enum Name {
        NEW_PACK, NEW_FILE, SAVE, RELOAD, RUN, IMPORT, CHECK, SNIPPET, TARGET, DRAW, FOLDER, FOLDER_OPEN, UNDO, REDO,
        DELETE, RENAME, COPY, SEARCH, PACK, DATABASE, LAYERS, MENU, CHEVRON, TOOLS
    }

    private static final Color ACCENT = new Color(0x4C9BE8);
    private static final Color GREEN = new Color(0x4FB66A);
    private static final Color AMBER = new Color(0xE0B84A);
    private static final Color RED = new Color(0xE0674F);

    private Icons() {
    }

    static Icon of(Name name) {
        return of(name, 16);
    }

    static Icon of(Name name, int size) {
        return of(name, size, null);
    }

    /** The icon drawn in one colour (where it would use the text colour), for the activity rail. */
    static Icon of(Name name, int size, Color tint) {
        return new Icon() {
            @Override
            public void paintIcon(Component c, Graphics g, int x, int y) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                g2.translate(x, y);
                g2.scale(size / 16.0, size / 16.0);
                g2.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Color fg = c != null && !c.isEnabled() ? Color.GRAY : tint != null ? tint : UIManager.getColor("Label.foreground");
                paint(g2, name, fg == null ? Color.LIGHT_GRAY : fg);
                g2.dispose();
            }

            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }
        };
    }

    private static void paint(Graphics2D g, Name name, Color fg) {
        switch (name) {
            case NEW_PACK -> {
                g.setColor(fg);
                g.draw(new RoundRectangle2D.Double(2, 5, 12, 9, 2, 2));
                g.draw(new Path2D.Double() {{
                    moveTo(2, 5);
                    lineTo(5, 2);
                    lineTo(11, 2);
                    lineTo(14, 5);
                }});
                plus(g, GREEN, 8, 9.5);
            }
            case NEW_FILE -> {
                page(g, fg);
                plus(g, GREEN, 8, 9.5);
            }
            case SAVE -> {
                g.setColor(fg);
                g.draw(new RoundRectangle2D.Double(2.5, 2.5, 11, 11, 2, 2));
                g.drawRect(5, 2, 5, 4);
                g.drawRect(5, 9, 6, 4);
            }
            case RELOAD -> {
                g.setColor(AMBER);
                g.draw(new Arc2D.Double(3, 3, 10, 10, 40, 280, Arc2D.OPEN));
                g.fill(new Path2D.Double() {{
                    moveTo(11.5, 1.5);
                    lineTo(13.5, 6);
                    lineTo(8.5, 5);
                    closePath();
                }});
            }
            case RUN -> {
                g.setColor(GREEN);
                g.fill(new Path2D.Double() {{
                    moveTo(4.5, 2.5);
                    lineTo(13, 8);
                    lineTo(4.5, 13.5);
                    closePath();
                }});
            }
            case IMPORT -> {
                g.setColor(fg);
                g.drawLine(2, 10, 2, 14);
                g.drawLine(2, 14, 14, 14);
                g.drawLine(14, 14, 14, 10);
                g.setColor(ACCENT);
                g.drawLine(8, 2, 8, 10);
                g.drawLine(5, 7, 8, 10);
                g.drawLine(11, 7, 8, 10);
            }
            case CHECK -> {
                g.setColor(fg);
                g.draw(new Ellipse2D.Double(2, 2, 12, 12));
                g.setColor(GREEN);
                g.drawLine(5, 8, 7, 10);
                g.drawLine(7, 10, 11, 5);
            }
            case SNIPPET -> {
                g.setColor(ACCENT);
                g.draw(new Path2D.Double() {{
                    moveTo(6, 2.5);
                    curveTo(3.5, 2.5, 5.5, 8, 3, 8);
                    curveTo(5.5, 8, 3.5, 13.5, 6, 13.5);
                }});
                g.draw(new Path2D.Double() {{
                    moveTo(10, 2.5);
                    curveTo(12.5, 2.5, 10.5, 8, 13, 8);
                    curveTo(10.5, 8, 12.5, 13.5, 10, 13.5);
                }});
            }
            case TARGET -> {
                g.setColor(fg);
                g.draw(new Ellipse2D.Double(3.5, 3.5, 9, 9));
                g.setColor(RED);
                g.drawLine(8, 1, 8, 5);
                g.drawLine(8, 11, 8, 15);
                g.drawLine(1, 8, 5, 8);
                g.drawLine(11, 8, 15, 8);
            }
            case DRAW -> {
                g.setColor(fg);
                g.draw(new Path2D.Double() {{
                    moveTo(8, 1.5);
                    lineTo(14, 4.75);
                    lineTo(14, 11.25);
                    lineTo(8, 14.5);
                    lineTo(2, 11.25);
                    lineTo(2, 4.75);
                    closePath();
                }});
                g.setColor(ACCENT);
                g.drawLine(8, 8, 8, 14);
                g.drawLine(8, 8, 2, 5);
                g.drawLine(8, 8, 14, 5);
            }
            case FOLDER -> {
                g.setColor(AMBER);
                g.fill(new Path2D.Double() {{
                    moveTo(1.5, 4);
                    lineTo(6, 4);
                    lineTo(7.5, 5.5);
                    lineTo(14.5, 5.5);
                    lineTo(14.5, 13);
                    lineTo(1.5, 13);
                    closePath();
                }});
            }
            case FOLDER_OPEN -> {
                g.setColor(AMBER);
                g.draw(new Path2D.Double() {{
                    moveTo(1.5, 12.5);
                    lineTo(1.5, 4);
                    lineTo(6, 4);
                    lineTo(7.5, 5.5);
                    lineTo(13, 5.5);
                    lineTo(13, 7);
                }});
                g.fill(new Path2D.Double() {{
                    moveTo(3.5, 7.5);
                    lineTo(15, 7.5);
                    lineTo(13, 13);
                    lineTo(1.5, 13);
                    closePath();
                }});
            }
            case UNDO, REDO -> {
                g.setColor(fg);
                boolean undo = name == Name.UNDO;
                g.draw(new Path2D.Double() {{
                    moveTo(undo ? 5 : 11, 4);
                    curveTo(undo ? 12 : 4, 3, undo ? 14 : 2, 11, undo ? 8 : 8, 12);
                }});
                g.drawLine(undo ? 5 : 11, 4, undo ? 5 : 11, 8);
                g.drawLine(undo ? 5 : 11, 4, undo ? 9 : 7, 4);
            }
            case DELETE -> {
                g.setColor(RED);
                g.drawLine(3, 4, 13, 4);
                g.drawLine(6, 4, 6, 2);
                g.drawLine(6, 2, 10, 2);
                g.drawLine(10, 2, 10, 4);
                g.draw(new RoundRectangle2D.Double(4, 4, 8, 10, 1.5, 1.5));
                g.drawLine(7, 7, 7, 11);
                g.drawLine(9, 7, 9, 11);
            }
            case RENAME -> {
                g.setColor(fg);
                g.drawLine(3, 13, 13, 13);
                g.setColor(ACCENT);
                g.drawLine(4, 10, 11, 3);
                g.drawLine(11, 3, 13, 5);
                g.drawLine(13, 5, 6, 12);
            }
            case COPY -> {
                g.setColor(fg);
                g.draw(new RoundRectangle2D.Double(5, 5, 9, 9, 2, 2));
                g.draw(new Path2D.Double() {{
                    moveTo(3, 11);
                    lineTo(3, 3);
                    lineTo(11, 3);
                }});
            }
            case SEARCH -> {
                g.setColor(fg);
                g.draw(new Ellipse2D.Double(2.5, 2.5, 8, 8));
                g.drawLine(9, 9, 14, 14);
            }
            case DATABASE -> {
                g.setColor(fg);
                g.draw(new Ellipse2D.Double(3, 2, 10, 4));
                g.drawLine(3, 4, 3, 12);
                g.drawLine(13, 4, 13, 12);
                g.draw(new Arc2D.Double(3, 10, 10, 4, 180, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Double(3, 6, 10, 4, 180, 180, Arc2D.OPEN));
            }
            case LAYERS -> {
                g.setColor(fg);
                g.draw(new Path2D.Double() {{
                    moveTo(8, 2);
                    lineTo(14, 5);
                    lineTo(8, 8);
                    lineTo(2, 5);
                    closePath();
                }});
                g.draw(new Path2D.Double() {{
                    moveTo(2, 8);
                    lineTo(8, 11);
                    lineTo(14, 8);
                }});
                g.draw(new Path2D.Double() {{
                    moveTo(2, 11);
                    lineTo(8, 14);
                    lineTo(14, 11);
                }});
            }
            case MENU -> {
                g.setColor(fg);
                g.fill(new Ellipse2D.Double(7, 3, 2, 2));
                g.fill(new Ellipse2D.Double(7, 7, 2, 2));
                g.fill(new Ellipse2D.Double(7, 11, 2, 2));
            }
            case CHEVRON -> {
                g.setColor(fg);
                g.drawLine(4, 6, 8, 10);
                g.drawLine(8, 10, 12, 6);
            }
            case TOOLS -> {
                g.setColor(fg);
                g.drawLine(2, 4, 14, 4);
                g.drawLine(2, 8, 14, 8);
                g.drawLine(2, 12, 14, 12);
                g.fill(new Ellipse2D.Double(9, 2.5, 3, 3));
                g.fill(new Ellipse2D.Double(4, 6.5, 3, 3));
                g.fill(new Ellipse2D.Double(8, 10.5, 3, 3));
            }
            case PACK -> {
                g.setColor(fg);
                g.draw(new Path2D.Double() {{
                    moveTo(8, 1.5);
                    lineTo(14, 4.5);
                    lineTo(14, 11.5);
                    lineTo(8, 14.5);
                    lineTo(2, 11.5);
                    lineTo(2, 4.5);
                    closePath();
                }});
                g.setColor(GREEN);
                g.drawLine(2, 5, 8, 8);
                g.drawLine(14, 5, 8, 8);
                g.drawLine(8, 8, 8, 14);
            }
        }
    }

    private static void page(Graphics2D g, Color fg) {
        g.setColor(fg);
        g.draw(new Path2D.Double() {{
            moveTo(3.5, 1.5);
            lineTo(9.5, 1.5);
            lineTo(12.5, 4.5);
            lineTo(12.5, 14.5);
            lineTo(3.5, 14.5);
            closePath();
        }});
    }

    private static void plus(Graphics2D g, Color colour, double cx, double cy) {
        g.setColor(colour);
        g.draw(new java.awt.geom.Line2D.Double(cx - 3, cy, cx + 3, cy));
        g.draw(new java.awt.geom.Line2D.Double(cx, cy - 3, cx, cy + 3));
    }
}
