package me.m0dii.modules.datapack.ui;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** The frame around the editor: the activity rail, header pieces and titled side panels. */
final class Chrome {
    private Chrome() {
    }

    static Color accent() {
        Color c = UIManager.getColor("Component.accentColor");
        return c != null ? c : new Color(0x4FB66A);
    }

    static Color muted() {
        Color c = UIManager.getColor("Label.disabledForeground");
        return c != null ? c : Color.GRAY;
    }

    /** A square toggle on the activity rail; the selected one carries a bar on its left edge and the accent colour. */
    static JToggleButton railButton(Icons.Name icon, String tip, ButtonGroup group, Runnable onSelect) {
        JToggleButton button = new JToggleButton() {
            private boolean hover;

            {
                addMouseListener(new MouseAdapter() {
                    @Override
                    public void mouseEntered(MouseEvent e) {
                        hover = true;
                        repaint();
                    }

                    @Override
                    public void mouseExited(MouseEvent e) {
                        hover = false;
                        repaint();
                    }
                });
            }

            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int h = getHeight();
                if (isSelected() || hover) {
                    Color base = accent();
                    g2.setColor(new Color(base.getRed(), base.getGreen(), base.getBlue(), isSelected() ? 36 : 18));
                    g2.fillRoundRect(4, 2, w - 8, h - 4, 8, 8);
                }
                if (isSelected()) {
                    g2.setColor(accent());
                    g2.fillRoundRect(0, 8, 3, h - 16, 3, 3);
                }
                Color tint = isSelected() ? accent() : hover ? UIManager.getColor("Label.foreground") : muted();
                Icon icon = Icons.of(Icons.Name.valueOf(getActionCommand()), 20, tint);
                icon.paintIcon(this, g2, (w - 20) / 2, (h - 20) / 2);
                g2.dispose();
            }
        };
        button.setActionCommand(icon.name());
        button.setToolTipText(tip);
        button.setFocusable(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setPreferredSize(new Dimension(44, 40));
        button.setMaximumSize(new Dimension(44, 40));
        group.add(button);
        button.addActionListener(e -> onSelect.run());
        return button;
    }

    /** A side panel with a small caps title above its content. */
    static JComponent titled(String title, JComponent body, JComponent... actions) {
        JPanel panel = new JPanel(new BorderLayout());
        JPanel head = new JPanel(new BorderLayout());
        head.setBorder(BorderFactory.createEmptyBorder(10, 12, 6, 6));
        JLabel label = new JLabel(title.toUpperCase());
        label.setFont(label.getFont().deriveFont(Font.BOLD, label.getFont().getSize2D() - 1.5f));
        label.setForeground(muted());
        head.add(label, BorderLayout.WEST);
        if (actions.length > 0) {
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
            right.setOpaque(false);
            for (JComponent action : actions) {
                right.add(action);
            }
            head.add(right, BorderLayout.EAST);
        }
        panel.add(head, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    /** A rounded outline button: the header's pack picker and "New Content". */
    static JButton pill(String text, Icon icon, boolean primary) {
        JButton button = new JButton(text, icon);
        button.setFocusable(false);
        button.setIconTextGap(7);
        button.putClientProperty("JButton.buttonType", "roundRect");
        button.putClientProperty("JComponent.minimumHeight", 30);
        String hex = String.format("#%06X", accent().getRGB() & 0xFFFFFF);
        // Fully rounded ends; the primary one is outlined in the accent colour.
        button.putClientProperty("FlatLaf.style", primary
                ? "arc: 8; borderColor: " + hex + "; foreground: " + hex + "; margin: 3,14,3,16"
                : "arc: 8; margin: 3,12,3,14");
        return button;
    }

    /** A flat icon-only button for the header's right side. */
    static JButton iconButton(Icons.Name icon, String tip, Runnable action) {
        JButton button = new JButton(Icons.of(icon, 18));
        button.setToolTipText(tip);
        button.setFocusable(false);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.addActionListener(e -> action.run());
        return button;
    }

    /** A one-pixel outline with round corners. */
    record RoundedBorder(Color colour, int arc) implements javax.swing.border.Border {
        @Override
        public void paintBorder(Component c, Graphics g, int x, int y, int width, int height) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(colour);
            g2.drawRoundRect(x, y, width - 1, height - 1, arc, arc);
            g2.dispose();
        }

        @Override
        public Insets getBorderInsets(Component c) {
            return new Insets(1, 1, 1, 1);
        }

        @Override
        public boolean isBorderOpaque() {
            return false;
        }
    }
}
