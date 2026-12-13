package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.IsoScene;

import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.util.List;

/** An isometric picture of blocks you can turn with the buttons or by dragging, and zoom with the wheel. */
final class SceneView extends JPanel {
    private final Surface surface = new Surface();
    private final JLabel info = new JLabel(" ");
    private List<IsoScene.Voxel> voxels = List.of();
    private int yaw;
    private int scale = 6;
    private BufferedImage picture;
    private int generation;

    SceneView() {
        super(new BorderLayout());
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        JButton left = new JButton("⟲");
        left.setToolTipText("Turn left");
        left.addActionListener(e -> turn(-1));
        JButton right = new JButton("⟳");
        right.setToolTipText("Turn right");
        right.addActionListener(e -> turn(1));
        JButton in = new JButton("+");
        in.addActionListener(e -> zoom(1));
        JButton out = new JButton("−");
        out.addActionListener(e -> zoom(-1));
        bar.add(left);
        bar.add(right);
        bar.add(out);
        bar.add(in);
        bar.add(Box.createHorizontalStrut(10));
        bar.add(info);
        add(bar, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(surface);
        scroll.getViewport().setBackground(new Color(0x14161A));
        add(scroll, BorderLayout.CENTER);
        MouseAdapter mouse = new MouseAdapter() {
            private int pressedX;

            @Override
            public void mousePressed(MouseEvent e) {
                pressedX = e.getX();
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                int moved = e.getX() - pressedX;
                if (Math.abs(moved) > 60) {
                    turn(moved > 0 ? 1 : -1);
                }
            }

            @Override
            public void mouseWheelMoved(java.awt.event.MouseWheelEvent e) {
                zoom(e.getWheelRotation() < 0 ? 1 : -1);
            }
        };
        surface.addMouseListener(mouse);
        surface.addMouseWheelListener(mouse);
    }

    void show(List<IsoScene.Voxel> blocks) {
        this.voxels = blocks;
        if (!blocks.isEmpty()) {
            int minX = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE;
            int maxZ = Integer.MIN_VALUE;
            for (IsoScene.Voxel v : blocks) {
                minX = Math.min(minX, v.x());
                maxX = Math.max(maxX, v.x());
                minZ = Math.min(minZ, v.z());
                maxZ = Math.max(maxZ, v.z());
            }
            int span = Math.max(maxX - minX, maxZ - minZ) + 1;
            scale = Math.clamp(360 / span, 1, 12);
        }
        redraw();
    }

    private void turn(int by) {
        yaw = Math.floorMod(yaw + by, 4);
        redraw();
    }

    private void zoom(int by) {
        scale = Math.clamp(scale + by, 1, 24);
        redraw();
    }

    private void redraw() {
        int mine = ++generation;
        List<IsoScene.Voxel> snapshot = voxels;
        int turns = yaw;
        int size = scale;
        info.setText("Drawing…");
        Thread worker = new Thread(() -> {
            IsoScene.Picture result = IsoScene.render(snapshot, turns, size);
            SwingUtilities.invokeLater(() -> {
                if (mine == generation) {
                    picture = result.image();
                    info.setText(snapshot.size() + " blocks, " + result.voxels() + " drawn");
                    surface.revalidate();
                    surface.repaint();
                }
            });
        }, "m0-scene");
        worker.setDaemon(true);
        worker.start();
    }

    private final class Surface extends JComponent {
        @Override
        public Dimension getPreferredSize() {
            return picture == null ? new Dimension(200, 200) : new Dimension(picture.getWidth() + 20, picture.getHeight() + 20);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (picture != null) {
                int x = Math.max(10, (getWidth() - picture.getWidth()) / 2);
                int y = Math.max(10, (getHeight() - picture.getHeight()) / 2);
                g.drawImage(picture, x, y, null);
            }
        }
    }
}
