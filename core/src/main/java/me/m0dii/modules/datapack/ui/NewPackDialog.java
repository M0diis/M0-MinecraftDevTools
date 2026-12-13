package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.PackWorkspace;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

/** Asks for a new pack's folder, namespace and description, and says what is wrong before OK is pressed. */
final class NewPackDialog {
    record Result(String name, String namespace, String description) {
    }

    private NewPackDialog() {
    }

    /** @return the answers, or empty when cancelled */
    static Optional<Result> ask(Component parent, Path root, int[] format) {
        return ask(parent, root, format, false);
    }

    static Optional<Result> ask(Component parent, Path root, int[] format, boolean resource) {
        JTextField name = new JTextField("my_pack", 24);
        JTextField namespace = new JTextField("my_pack", 24);
        JTextField description = new JTextField("My datapack", 24);
        JLabel problem = new JLabel(" ");
        problem.setForeground(new Color(0xFF6B68));
        JLabel where = new JLabel(" ");
        where.setEnabled(false);
        boolean[] namespaceEdited = {false};

        JOptionPane pane = new JOptionPane(new Object[]{
                "Folder name", name, "Namespace", namespace, "Description", description,
                (resource ? "Resource pack format " : "Data pack format ") + format[0] + (format[1] > 0 ? "." + format[1] : ""), where, problem},
                JOptionPane.PLAIN_MESSAGE, JOptionPane.DEFAULT_OPTION);
        JButton create = new JButton("Create");
        JButton cancel = new JButton("Cancel");
        pane.setOptions(new Object[]{create, cancel});
        pane.setInitialValue(create);
        JDialog dialog = pane.createDialog(parent, resource ? "New Resource Pack" : "New Pack");
        create.addActionListener(e -> {
            pane.setValue(JOptionPane.OK_OPTION);
            dialog.setVisible(false);
        });
        cancel.addActionListener(e -> {
            pane.setValue(JOptionPane.CANCEL_OPTION);
            dialog.setVisible(false);
        });

        Runnable validate = () -> {
            String folder = name.getText().strip();
            String message = " ";
            if (folder.isEmpty() || folder.contains("/") || folder.contains("\\") || folder.startsWith(".")) {
                message = "Folder name: no slashes, and it cannot start with a dot.";
            } else if (Files.exists(root.resolve(folder))) {
                message = "\"" + folder + "\" already exists.";
            } else if (!PackWorkspace.validNamespace(namespace.getText().strip())) {
                message = "Namespace: only a-z, 0-9, _ . and -";
            }
            problem.setText(message);
            where.setText(root.getFileName() + "/" + folder + (resource ? "/assets/" : "/data/") + namespace.getText().strip() + (resource ? "/textures" : "/function"));
            create.setEnabled(message.isBlank());
        };
        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                changed();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }

            private void changed() {
                validate.run();
            }
        };
        name.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                follow();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                follow();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }

            /** The namespace tracks the folder name until someone types in it themselves. */
            private void follow() {
                if (!namespaceEdited[0]) {
                    namespace.setText(name.getText().strip().toLowerCase(java.util.Locale.ROOT)
                            .replaceAll("[^a-z0-9_.-]", "_"));
                }
            }
        });
        namespace.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyTyped(java.awt.event.KeyEvent e) {
                namespaceEdited[0] = true;
            }
        });
        name.getDocument().addDocumentListener(listener);
        namespace.getDocument().addDocumentListener(listener);
        validate.run();
        name.selectAll();
        dialog.setVisible(true);
        dialog.dispose();
        if (!Integer.valueOf(JOptionPane.OK_OPTION).equals(pane.getValue())) {
            return Optional.empty();
        }
        return Optional.of(new Result(name.getText().strip(), namespace.getText().strip(), description.getText()));
    }
}
