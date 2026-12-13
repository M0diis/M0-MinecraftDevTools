package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.PackWorkspace;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/** Asks where a copy of a game file or registry entry goes: which pack, which namespace and which name. */
final class CreateFromDialog {
    record Result(Path pack, String relativePath) {
    }

    private CreateFromDialog() {
    }

    /**
     * @param folder    data folder of the file, such as {@code recipe} or {@code tags/item}
     * @param source    the id being copied, such as {@code minecraft:stick}
     * @param extension file extension with the dot
     */
    static Optional<Result> ask(Component parent, List<Path> packs, Path preselected, Function<Path, String> namespaceOf,
                                String folder, String source, String extension) {
        return ask(parent, packs, preselected, namespaceOf, folder, source, extension, "data");
    }

    /** @param root {@code data} for data packs, {@code assets} for resource packs */
    static Optional<Result> ask(Component parent, List<Path> packs, Path preselected, Function<Path, String> namespaceOf,
                                String folder, String source, String extension, String root) {
        JComboBox<String> pack = new JComboBox<>(packs.stream().map(p -> p.getFileName().toString()).toArray(String[]::new));
        pack.setSelectedIndex(Math.max(0, preselected == null ? 0 : packs.indexOf(preselected)));
        JTextField namespace = new JTextField(namespaceOf.apply(packs.get(pack.getSelectedIndex())), 22);
        String path = source.contains(":") ? source.substring(source.indexOf(':') + 1) : source;
        JTextField name = new JTextField(path, 22);
        JLabel where = new JLabel(" ");
        where.setEnabled(false);
        JLabel problem = new JLabel(" ");
        problem.setForeground(new Color(0xFF6B68));
        JButton create = new JButton("Create");
        JButton cancel = new JButton("Cancel");

        String[] relative = {null};
        Runnable validate = () -> {
            String ns = namespace.getText().strip();
            String id = name.getText().strip();
            relative[0] = root + "/" + ns + "/" + folder + "/" + id + extension;
            where.setText(relative[0]);
            String message = " ";
            if (!PackWorkspace.validNamespace(ns)) {
                message = "Namespace: only a-z, 0-9, _ . and -";
            } else if (!id.matches("[a-z0-9_.-]+(/[a-z0-9_.-]+)*") || id.contains("..")) {
                message = "Name: only a-z, 0-9, _ . - (and / for folders).";
            } else if (Files.exists(packs.get(pack.getSelectedIndex()).resolve(relative[0]))) {
                message = "That file already exists in this pack.";
            } else if (ns.equals("minecraft")) {
                message = " ";
                where.setText(relative[0] + "  (overrides the game's file)");
            }
            problem.setText(message);
            create.setEnabled(message.isBlank());
        };
        DocumentListener changes = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                validate.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                validate.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        };
        namespace.getDocument().addDocumentListener(changes);
        name.getDocument().addDocumentListener(changes);
        pack.addActionListener(e -> {
            namespace.setText(namespaceOf.apply(packs.get(pack.getSelectedIndex())));
            validate.run();
        });

        JPanel form = new JPanel(new GridLayout(0, 1, 0, 2));
        form.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        form.add(new JLabel("Copy of " + source));
        form.add(new JLabel("Pack"));
        form.add(pack);
        form.add(new JLabel("Namespace (minecraft replaces the game's file)"));
        form.add(namespace);
        form.add(new JLabel("Name"));
        form.add(name);
        form.add(where);
        form.add(problem);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 4));
        buttons.add(create);
        buttons.add(cancel);

        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, "Create From " + source, Dialog.ModalityType.APPLICATION_MODAL);
        dialog.getContentPane().add(form, BorderLayout.CENTER);
        dialog.getContentPane().add(buttons, BorderLayout.SOUTH);
        dialog.getRootPane().setDefaultButton(create);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        boolean[] accepted = {false};
        create.addActionListener(e -> {
            accepted[0] = true;
            dialog.dispose();
        });
        cancel.addActionListener(e -> dialog.dispose());
        validate.run();
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        dialog.setVisible(true);
        return accepted[0] ? Optional.of(new Result(packs.get(pack.getSelectedIndex()), relative[0])) : Optional.empty();
    }
}
