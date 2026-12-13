package me.m0dii.modules.datapack.ui;

import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;

import javax.swing.*;
import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/** Shared editor font: a preferred monospace family, and one zoom level for every open editor. */
final class EditorFonts {
    private static final int MIN = 8;
    private static final int MAX = 28;
    private static final int DEFAULT = 14;
    private static final List<WeakReference<RSyntaxTextArea>> AREAS = new CopyOnWriteArrayList<>();
    private static int size = DEFAULT;
    private static String family;

    private EditorFonts() {
    }

    static void install(RSyntaxTextArea area) {
        AREAS.add(new WeakReference<>(area));
        area.setFont(font());
        area.addMouseWheelListener(e -> {
            if (e.isControlDown()) {
                adjust(e.getWheelRotation() < 0 ? 1 : -1);
                e.consume();
            }
        });
        bind(area, KeyEvent.VK_EQUALS, 1);
        bind(area, KeyEvent.VK_PLUS, 1);
        bind(area, KeyEvent.VK_ADD, 1);
        bind(area, KeyEvent.VK_MINUS, -1);
        bind(area, KeyEvent.VK_SUBTRACT, -1);
        bind(area, KeyEvent.VK_0, 0);
    }

    private static void bind(RSyntaxTextArea area, int key, int delta) {
        String name = "m0.zoom." + key;
        area.getInputMap().put(KeyStroke.getKeyStroke(key, InputEvent.CTRL_DOWN_MASK), name);
        area.getActionMap().put(name, new AbstractAction() {
            @Override
            public void actionPerformed(java.awt.event.ActionEvent e) {
                adjust(delta);
            }
        });
    }

    /** {@code delta} 0 resets. */
    static void adjust(int delta) {
        size = delta == 0 ? DEFAULT : Math.max(MIN, Math.min(MAX, size + delta));
        Font f = font();
        AREAS.removeIf(ref -> {
            RSyntaxTextArea area = ref.get();
            if (area == null) {
                return true;
            }
            area.setFont(f);
            return false;
        });
    }

    static Font font() {
        return new Font(family(), Font.PLAIN, size);
    }

    private static String family() {
        if (family == null) {
            Set<String> available = new HashSet<>(Arrays.asList(
                    GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            family = Font.MONOSPACED;
            for (String candidate : new String[]{"JetBrains Mono", "Cascadia Code", "Cascadia Mono", "Consolas",
                    "SF Mono", "Menlo", "DejaVu Sans Mono", "Liberation Mono", "Noto Sans Mono"}) {
                if (available.contains(candidate)) {
                    family = candidate;
                    break;
                }
            }
        }
        return family;
    }
}
