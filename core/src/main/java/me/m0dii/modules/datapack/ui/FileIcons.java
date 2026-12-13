package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import java.awt.*;
import java.nio.file.Path;

/** Small coloured badges that tell function, recipe, tag... files apart at a glance, and the star of a favourite. */
final class FileIcons {
    private static final Icon FUNCTION = new Badge("fn", new Color(0x4FB66A));
    private static final Icon TAG = new Badge("#", new Color(0x4C9BE8));
    private static final Icon RECIPE = new Badge("R", new Color(0xD08B3E));
    private static final Icon ADVANCEMENT = new Badge("A", new Color(0xE0B84A));
    private static final Icon LOOT = new Badge("L", new Color(0xB86AD8));
    private static final Icon PREDICATE = new Badge("P", new Color(0xE0674F));
    private static final Icon MODIFIER = new Badge("M", new Color(0x3DB8B0));
    private static final Icon PACK = new Badge("▣", new Color(0x8A93A6));
    private static final Icon IMAGE = new Badge("\u25A6", new Color(0xE0674F));
    private static final Icon NBT = new Badge("N", new Color(0x7FD8C8));
    private static final Icon MODEL = new Badge("3D", new Color(0xC792EA));
    private static final Icon LANG = new Badge("Aa", new Color(0x82AAFF));
    private static final Icon JSON = new Badge("{}", new Color(0x7F8AA3));

    private FileIcons() {
    }

    static Icon of(Path file) {
        return forPath(file.toString());
    }

    /** The badge for a path such as {@code data/ns/recipe/a.json}. */
    static Icon forPath(String path) {
        String p = path.replace('\\', '/');
        if (p.endsWith(".mcfunction") || p.contains("/function/")) {
            return FUNCTION;
        } else if (p.contains("/tags/")) {
            return TAG;
        } else if (p.contains("/recipe/")) {
            return RECIPE;
        } else if (p.contains("/advancement/")) {
            return ADVANCEMENT;
        } else if (p.contains("/loot_table/")) {
            return LOOT;
        } else if (p.contains("/predicate/")) {
            return PREDICATE;
        } else if (p.contains("/item_modifier/")) {
            return MODIFIER;
        } else if (p.endsWith(".mcmeta")) {
            return PACK;
        } else if (p.endsWith(".png")) {
            return IMAGE;
        } else if (p.endsWith(".nbt")) {
            return NBT;
        } else if (p.contains("/models/") || p.contains("/blockstates/")) {
            return MODEL;
        } else if (p.contains("/lang/")) {
            return LANG;
        }
        return JSON;
    }

    static Icon badge(String text, Color color) {
        return new Badge(text, color);
    }

    static Icon tag() {
        return TAG;
    }

    /** A favourite star followed by a picture, for list rows. */
    static Icon row(boolean starred, Icon icon) {
        return new RowIcon(starred, icon);
    }

    private record Badge(String text, Color color) implements Icon {
        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(color);
            g2.fillRoundRect(x, y + 1, 16, 14, 5, 5);
            g2.setColor(new Color(0x15171C));
            g2.setFont(g2.getFont().deriveFont(Font.BOLD, 9f));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, x + (16 - fm.stringWidth(text)) / 2, y + 1 + (14 + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }

        @Override
        public int getIconWidth() {
            return 16;
        }

        @Override
        public int getIconHeight() {
            return 16;
        }
    }

    private record RowIcon(boolean starred, Icon icon) implements Icon {
        private static final int STAR = 20;

        @Override
        public void paintIcon(Component c, Graphics g, int x, int y) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(starred ? new Color(0xF2C14E) : new Color(0x6B7280));
            g2.setFont(g2.getFont().deriveFont(14f));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(starred ? "★" : "☆", x + 2, y + (getIconHeight() + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
            icon.paintIcon(c, g, x + STAR, y + (getIconHeight() - icon.getIconHeight()) / 2);
        }

        @Override
        public int getIconWidth() {
            return STAR + icon.getIconWidth();
        }

        @Override
        public int getIconHeight() {
            return Math.max(18, icon.getIconHeight());
        }
    }
}
