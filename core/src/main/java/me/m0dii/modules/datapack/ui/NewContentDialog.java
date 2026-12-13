package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.PackTemplates;
import me.m0dii.modules.datapack.PackWorkspace;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Pick what to create from a searchable list with starred favourites, see the files it will make, and get told what is
 * wrong before Create is pressed. Tags are a template of their own that asks which registry the tag is for.
 */
final class NewContentDialog {
    private static final String FAVORITES = "templates";
    private static final java.util.regex.Pattern NAME = java.util.regex.Pattern.compile("[a-z0-9_.-]+(/[a-z0-9_.-]+)*");

    record Result(Path pack, PackTemplates.Template template, String namespace, String name) {
    }

    private NewContentDialog() {
    }

    /** One row of the list: a template, or the tag option. */
    private record Choice(String key, String title, String description, PackTemplates.Template template, boolean tag) {
        @Override
        public String toString() {
            return title;
        }
    }

    static Optional<Result> ask(Component parent, DatapackGame game, List<Path> packs, Path preselected,
                                Function<Path, String> namespaceOf, List<PackTemplates.Template> available, boolean tags) {
        List<Choice> choices = new ArrayList<>();
        if (tags) {
            choices.add(new Choice("tag", "Tag", "A list of blocks, items, entities... that other files can refer to as #tag.",
                    null, true));
        }
        for (PackTemplates.Template t : available) {
            choices.add(new Choice(t.id(), t.title(), t.description(), t, false));
        }

        JTextField search = new JTextField(16);
        search.putClientProperty("JTextField.placeholderText", "Search");
        JToggleButton starred = new JToggleButton("★");
        starred.setToolTipText("Only favourites");
        DefaultListModel<Choice> model = new DefaultListModel<>();
        JList<Choice> list = new JList<>(model);
        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setCellRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> l, Object value, int index, boolean selected, boolean focus) {
                Choice choice = (Choice) value;
                boolean star = Favorites.all(FAVORITES).contains(choice.key());
                JLabel label = (JLabel) super.getListCellRendererComponent(l, value, index, selected, focus);
                label.setText(choice.title());
                label.setIcon(FileIcons.row(star, choice.tag() ? FileIcons.tag()
                        : FileIcons.forPath(choice.template().sources().keySet().iterator().next())));
                return label;
            }
        });

        JComboBox<String> pack = new JComboBox<>(packs.stream().map(p -> p.getFileName().toString()).toArray(String[]::new));
        int selectedIndex = preselected == null ? -1 : packs.indexOf(preselected);
        pack.setSelectedIndex(Math.max(0, selectedIndex));
        JTextField namespace = new JTextField(namespaceOf.apply(packs.get(pack.getSelectedIndex())), 18);
        JTextField name = new JTextField("example", 18);
        JComboBox<String> registry = new JComboBox<>(game.registryNames().toArray(String[]::new));
        registry.setSelectedItem("minecraft:block");
        JLabel registryLabel = new JLabel("Tag for");
        JLabel description = new JLabel(" ");
        JTextArea preview = new JTextArea(5, 40);
        preview.setEditable(false);
        preview.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JLabel problem = new JLabel(" ");
        problem.setForeground(new Color(0xFF6B68));
        JButton create = new JButton("Create");
        JButton cancel = new JButton("Cancel");

        Runnable fill = () -> {
            Set<String> stars = Favorites.all(FAVORITES);
            String query = search.getText().strip().toLowerCase(Locale.ROOT);
            Choice keep = list.getSelectedValue();
            model.clear();
            choices.stream()
                    .filter(c -> (!starred.isSelected() || stars.contains(c.key()))
                            && (query.isEmpty() || c.title().toLowerCase(Locale.ROOT).contains(query)
                            || c.description().toLowerCase(Locale.ROOT).contains(query)))
                    .sorted((a, b) -> stars.contains(a.key()) == stars.contains(b.key()) ? 0 : stars.contains(a.key()) ? -1 : 1)
                    .forEach(model::addElement);
            if (keep != null && model.contains(keep)) {
                list.setSelectedValue(keep, true);
            } else if (!model.isEmpty()) {
                list.setSelectedIndex(0);
            }
        };

        Result[] answer = {null};
        Runnable[] validate = {null};
        validate[0] = () -> {
            Choice choice = list.getSelectedValue();
            boolean tag = choice != null && choice.tag();
            registry.setVisible(tag);
            registryLabel.setVisible(tag);
            description.setText(choice == null ? " " : choice.description());
            answer[0] = null;
            if (choice == null) {
                problem.setText("Pick something to create.");
                preview.setText("");
                create.setEnabled(false);
                return;
            }
            PackTemplates.Template template = choice.tag() ? tagTemplate((String) registry.getSelectedItem(), game) : choice.template();
            String ns = namespace.getText().strip();
            String id = name.getText().strip();
            Path target = packs.get(pack.getSelectedIndex());
            Map<String, String> files = template.files(ns.isEmpty() ? "namespace" : ns, id.isEmpty() ? "name" : id);
            StringBuilder lines = new StringBuilder();
            int existing = 0;
            for (String file : files.keySet()) {
                boolean exists = Files.exists(target.resolve(file));
                existing += exists ? 1 : 0;
                lines.append(exists ? "(exists) " : "+ ").append(file).append('\n');
            }
            preview.setText(lines.toString());
            preview.setCaretPosition(0);
            String message = " ";
            if (!PackWorkspace.validNamespace(ns)) {
                message = "Namespace: only a-z, 0-9, _ . and -";
            } else if (!NAME.matcher(id).matches() || id.contains("..")) {
                message = "Name: only a-z, 0-9, _ . - (and / for folders).";
            } else if (existing == files.size() && files.keySet().stream().noneMatch(f -> f.contains("/tags/"))) {
                message = "Every file already exists in this pack.";
            }
            problem.setText(message);
            create.setEnabled(message.isBlank());
            if (message.isBlank()) {
                answer[0] = new Result(target, template, ns, id);
            }
        };

        DocumentListener changes = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                validate[0].run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                validate[0].run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        };
        name.getDocument().addDocumentListener(changes);
        namespace.getDocument().addDocumentListener(changes);
        registry.addActionListener(e -> validate[0].run());
        list.addListSelectionListener(e -> validate[0].run());
        pack.addActionListener(e -> {
            namespace.setText(namespaceOf.apply(packs.get(pack.getSelectedIndex())));
            validate[0].run();
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                fill.run();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                fill.run();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        starred.addActionListener(e -> fill.run());
        list.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int index = list.locationToIndex(e.getPoint());
                if (index < 0 || !list.getCellBounds(index, index).contains(e.getPoint())) {
                    return;
                }
                if (e.getX() < 28) {
                    Favorites.toggle(FAVORITES, model.get(index).key());
                    fill.run();
                } else if (e.getClickCount() == 2 && create.isEnabled()) {
                    create.doClick();
                }
            }
        });
        list.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.VK_SPACE && list.getSelectedValue() != null) {
                    Favorites.toggle(FAVORITES, list.getSelectedValue().key());
                    fill.run();
                }
            }
        });

        JPanel top = new JPanel(new BorderLayout(4, 0));
        top.add(search, BorderLayout.CENTER);
        top.add(starred, BorderLayout.EAST);
        JPanel left = new JPanel(new BorderLayout(0, 4));
        left.add(top, BorderLayout.NORTH);
        left.add(new JScrollPane(list), BorderLayout.CENTER);
        left.setPreferredSize(new Dimension(220, 300));

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 2, 2, 2);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        c.gridx = 0;
        c.gridwidth = 2;
        c.gridy = 0;
        form.add(description, c);
        c.gridwidth = 1;
        String[] labels = {"Pack", "Namespace", "Name"};
        Component[] inputs = {pack, namespace, name};
        for (int i = 0; i < labels.length; i++) {
            c.gridy = i + 1;
            c.gridx = 0;
            c.weightx = 0;
            form.add(new JLabel(labels[i]), c);
            c.gridx = 1;
            c.weightx = 1;
            form.add(inputs[i], c);
        }
        c.gridy = 4;
        c.gridx = 0;
        c.weightx = 0;
        form.add(registryLabel, c);
        c.gridx = 1;
        c.weightx = 1;
        form.add(registry, c);
        c.gridy = 5;
        c.gridx = 0;
        c.gridwidth = 2;
        c.fill = GridBagConstraints.BOTH;
        c.weighty = 1;
        JScrollPane previewScroll = new JScrollPane(preview);
        previewScroll.setBorder(BorderFactory.createTitledBorder("Files"));
        form.add(previewScroll, c);
        c.gridy = 6;
        c.weighty = 0;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(problem, c);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        buttons.add(create);
        buttons.add(cancel);
        JPanel body = new JPanel(new BorderLayout(8, 8));
        body.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        body.add(left, BorderLayout.WEST);
        body.add(form, BorderLayout.CENTER);
        body.add(buttons, BorderLayout.SOUTH);

        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        JDialog dialog = new JDialog(owner, "New Content", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setContentPane(body);
        dialog.getRootPane().setDefaultButton(create);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        boolean[] accepted = {false};
        create.addActionListener(e -> {
            accepted[0] = answer[0] != null;
            dialog.dispose();
        });
        cancel.addActionListener(e -> dialog.dispose());
        fill.run();
        validate[0].run();
        dialog.pack();
        dialog.setLocationRelativeTo(parent);
        name.selectAll();
        name.requestFocusInWindow();
        dialog.setVisible(true);
        return accepted[0] ? Optional.of(answer[0]) : Optional.empty();
    }

    /** An empty tag file in the folder vanilla reads tags of this registry from. */
    static PackTemplates.Template tagTemplate(String registry, DatapackGame game) {
        String dir = registry == null ? "block" : game.elementsDir(registry);
        return new PackTemplates.Template("tag", "Tag", "A tag for " + registry,
                Map.of("data/{ns}/tags/" + dir + "/{name}.json", "{\n  \"values\": []\n}\n"));
    }
}
