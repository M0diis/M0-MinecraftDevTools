package me.m0dii.modules.datapack.ui;

import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.JsonTools;
import me.m0dii.modules.datapack.Mcfunction;
import me.m0dii.modules.datapack.Problem;
import me.m0dii.modules.scripting.ide.LineOps;
import org.fife.ui.rsyntaxtextarea.RSyntaxTextArea;
import org.fife.ui.rsyntaxtextarea.SquiggleUnderlineHighlightPainter;
import org.fife.ui.rsyntaxtextarea.SyntaxConstants;
import org.fife.ui.rsyntaxtextarea.Theme;
import org.fife.ui.rtextarea.RTextScrollPane;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.BadLocationException;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/** One open file: the text editor, and for JSON a generated form beside it. */
final class EditorTab extends JPanel implements Undoable {
    private static final java.util.regex.Pattern DIALOG_FILE =
            java.util.regex.Pattern.compile("data/([^/]+)/dialog/(.+)\\.json$");
    private static final java.util.regex.Pattern FONT_FILE =
            java.util.regex.Pattern.compile("assets/([^/]+)/font/(.+)\\.json$");
    private static final java.util.regex.Pattern POOL_FILE =
            java.util.regex.Pattern.compile("data/([^/]+)/worldgen/template_pool/(.+)\\.json$");
    private static final java.util.regex.Pattern MODEL_FILE =
            java.util.regex.Pattern.compile("assets/([^/]+)/models/(.+)\\.json$");
    private static final java.util.regex.Pattern TAG_FILE =
            java.util.regex.Pattern.compile("data/[^/]+/tags/(.+)/[^/]+\\.json$");
    final RSyntaxTextArea text = new RSyntaxTextArea();
    private final DatapackGame game;
    private final Consumer<EditorTab> stateChanged;
    private final boolean function;
    private final boolean json;
    private final CompletionPopup popup;
    private final Timer diagnose;
    private final Timer suggest;
    private final AssetSource assets;
    private FormView form;
    /** Set by the window: saves every open file, and adds a dialog to a tag such as the pause menu. */
    java.util.function.Supplier<Boolean> saveEverything = () -> true;
    java.util.function.Supplier<String> createDialogFont = () -> null;
    java.util.function.Consumer<String> graphAction = id -> {
    };
    /** The ids of the dialogs in the datapacks, for choosing what a clicked glyph opens. */
    java.util.function.Supplier<java.util.List<String>> dialogIds = java.util.List::of;
    /** Opens a font (such as {@code my:icons}) in the glyph editor. */
    java.util.function.Consumer<String> editFontAction = id -> {
    };
    /** Puts a glyph (font id, character) into a dialog the user picks. */
    java.util.function.BiConsumer<String, Integer> glyphToDialogAction = (font, code) -> {
    };
    java.util.function.BiConsumer<String, String> tagAction = (tag, id) -> {
    };
    private boolean formStale;
    private JLabel validity;
    private JTextArea errorBox;
    private JComponent errorPanel;
    private Path file;
    private String saved;
    long modified;
    private List<Problem> problems = List.of();
    private int revision;
    private boolean fromForm;
    private boolean completing;

    EditorTab(DatapackGame game, AssetSource assets, Path file, String content, Consumer<EditorTab> stateChanged) {
        super(new BorderLayout());
        this.game = game;
        this.assets = assets;
        this.file = file;
        this.saved = content;
        this.stateChanged = stateChanged;
        String name = file.getFileName().toString();
        function = name.endsWith(".mcfunction");
        json = name.endsWith(".json") || name.endsWith(".mcmeta");

        text.setSyntaxEditingStyle(function ? "text/mcfunction"
                : json ? SyntaxConstants.SYNTAX_STYLE_JSON : SyntaxConstants.SYNTAX_STYLE_NONE);
        applyTheme();
        text.setText(content);
        text.setCaretPosition(0);
        text.discardAllEdits();
        text.setTabSize(2);
        text.setTabsEmulated(true);
        text.setMarkOccurrences(true);
        text.setCodeFoldingEnabled(json);
        ToolTipManager.sharedInstance().registerComponent(text);
        text.setToolTipSupplier((area, event) -> {
            int offset = area.viewToModel2D(event.getPoint());
            try {
                int line = area.getLineOfOffset(offset);
                return problems.stream().filter(p -> p.line() == line).map(Problem::message).findFirst()
                        .orElse(coverageTips.get(line));
            } catch (BadLocationException e) {
                return null;
            }
        });

        popup = new CompletionPopup(text, this::insertCompletion);
        diagnose = new Timer(300, e -> runDiagnostics());
        diagnose.setRepeats(false);
        suggest = new Timer(120, e -> requestCompletions());
        suggest.setRepeats(false);

        text.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                edited(e.getLength() == 1);
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                edited(false);
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
            }
        });
        bind("m0.complete", KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, InputEvent.CTRL_DOWN_MASK), this::requestCompletions);
        bind("m0.comment", KeyStroke.getKeyStroke(KeyEvent.VK_SLASH, InputEvent.CTRL_DOWN_MASK), () -> {
            if (function) {
                int caret = text.getCaretPosition();
                int mark = text.getCaret().getMark();
                LineOps.Edit edit = LineOps.toggleComment(text.getText(), caret, mark == caret ? -1 : mark, "#");
                text.replaceRange(edit.text(), 0, text.getDocument().getLength());
                text.setCaretPosition(edit.anchor() < 0 ? edit.cursor() : edit.anchor());
                if (edit.anchor() >= 0) {
                    text.moveCaretPosition(edit.cursor());
                }
            }
        });

        if (json) {
            // Ids dragged in from the tree land as "ns:id" unless the caret is already inside quotes; everything
            // else (dragging text, plain strings) keeps the editor's own handling.
            java.awt.dnd.DropTarget plain = text.getDropTarget();
            java.awt.dnd.DropTargetListener listener = new java.awt.dnd.DropTargetListener() {
                @Override
                public void dragEnter(java.awt.dnd.DropTargetDragEvent e) {
                    plain.dragEnter(e);
                }

                @Override
                public void dragOver(java.awt.dnd.DropTargetDragEvent e) {
                    plain.dragOver(e);
                }

                @Override
                public void dropActionChanged(java.awt.dnd.DropTargetDragEvent e) {
                    plain.dropActionChanged(e);
                }

                @Override
                public void dragExit(java.awt.dnd.DropTargetEvent e) {
                    plain.dragExit(e);
                }

                @Override
                public void drop(java.awt.dnd.DropTargetDropEvent e) {
                    if (!e.getTransferable().isDataFlavorSupported(ProjectTree.PATH)) {
                        plain.drop(e);
                        return;
                    }
                    try {
                        e.acceptDrop(java.awt.dnd.DnDConstants.ACTION_COPY);
                        String id = (String) e.getTransferable().getTransferData(java.awt.datatransfer.DataFlavor.stringFlavor);
                        int at = text.viewToModel2D(e.getLocation());
                        String before = text.getText(0, Math.max(0, at));
                        String lastLine = before.substring(before.lastIndexOf('\n') + 1);
                        long quotes = lastLine.chars().filter(ch -> ch == '"').count();
                        text.insert(quotes % 2 == 1 ? id : "\"" + id + "\"", at);
                        text.requestFocusInWindow();
                        e.dropComplete(true);
                    } catch (Exception ex) {
                        e.dropComplete(false);
                    }
                }
            };
            text.setDropTarget(new java.awt.dnd.DropTarget(text, java.awt.dnd.DnDConstants.ACTION_COPY_OR_MOVE, listener, true));
        }
        RTextScrollPane editorScroll = new RTextScrollPane(text);
        editorScroll.setBorder(null);
        EditorTheme.gutter(editorScroll);
        FindBar findBar = new FindBar(text);
        JPanel editorWithFind = new JPanel(new BorderLayout());
        editorWithFind.add(findBar, BorderLayout.NORTH);
        editorWithFind.add(editorScroll, BorderLayout.CENTER);
        if (json) {
            errorBox = new JTextArea();
            errorBox.setEditable(false);
            errorBox.setLineWrap(true);
            errorBox.setWrapStyleWord(true);
            errorBox.setOpaque(false);
            errorBox.setForeground(new Color(0xFF7A72));
            errorBox.setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
            JPanel errorCard = new JPanel(new BorderLayout());
            errorCard.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createEmptyBorder(6, 8, 8, 8),
                    new RoundedLine(new Color(0x8A3B37), 8)));
            errorCard.setBackground(new Color(0x3A2224));
            errorCard.add(errorBox, BorderLayout.CENTER);
            errorCard.setVisible(false);
            errorPanel = errorCard;
            editorWithFind.add(errorCard, BorderLayout.SOUTH);
        }
        if (json) {
            Consumer<String> fromFormText = updated -> {
                fromForm = true;
                text.replaceRange(updated, 0, text.getDocument().getLength());
                text.setCaretPosition(0);
                fromForm = false;
            };
            String path = file.toString().replace('\\', '/');
            java.util.regex.Matcher tagFile = TAG_FILE.matcher(path);
            if (tagFile.find()) {
                String registry = "minecraft:" + tagFile.group(1);
                form = new TagFormPanel(registry, () -> tagCandidates(registry), id -> GameIcons.of(game, id, this), fromFormText);
            } else if (MODEL_FILE.matcher(path).find()) {
                java.util.regex.Matcher model = MODEL_FILE.matcher(path);
                model.find();
                form = new ModelFormPanel(assets, model.group(1) + ":" + model.group(2),
                        changed -> new JsonFormPanel(this::suggestionsFor, this::hintsFor, changed), fromFormText);
            } else if (DIALOG_FILE.matcher(path).find()) {
                java.util.regex.Matcher dialogFile = DIALOG_FILE.matcher(path);
                dialogFile.find();
                form = new DialogDesigner(game, assets, dialogFile.group(1) + ":" + dialogFile.group(2), fromFormText,
                        (tag, id) -> tagAction.accept(tag, id), () -> createDialogFont.get(), id -> graphAction.accept(id), id -> editFontAction.accept(id), () -> dialogIds.get());
            } else if (FONT_FILE.matcher(path).find()) {
                java.util.regex.Matcher fontFile = FONT_FILE.matcher(path);
                fontFile.find();
                form = new FontFormPanel(assets, game, fontFile.group(1) + ":" + fontFile.group(2), fromFormText,
                        (font, code) -> glyphToDialogAction.accept(font, code));
            } else if (POOL_FILE.matcher(path).find()) {
                java.util.regex.Matcher pool = POOL_FILE.matcher(path);
                pool.find();
                form = new PoolFormPanel(assets, pool.group(1) + ":" + pool.group(2));
            } else if (path.contains("/recipe/")) {
                form = new RecipeFormPanel(this::suggestionsFor, id -> GameIcons.of(game, id, this), fromFormText);
            } else {
                form = new JsonFormPanel(this::suggestionsFor, this::hintsFor, fromFormText);
            }
            form.load(content);
            JComponent formView = (JComponent) form;
            JComponent formScroll = form instanceof JsonFormPanel ? new JScrollPane(formView) : formView;
            formScroll.setBorder(null);
            JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, formScroll, editorWithFind);
            split.setResizeWeight(0.55);
            // The designers need room for their own preview; the raw JSON can be narrower.
            boolean wide = form instanceof DialogDesigner || form instanceof FontFormPanel;
            split.setResizeWeight(wide ? 0.75 : 0.55);
            split.setDividerLocation(wide ? 800 : 470);
            SplitMemory.remember(split, "form." + form.getClass().getSimpleName());
            add(documentBar(split, formScroll, editorWithFind), BorderLayout.NORTH);
            add(split, BorderLayout.CENTER);
        } else {
            add(editorWithFind, BorderLayout.CENTER);
        }
        diagnose.restart();
    }

    void refreshFormIfModel() {
        if (form instanceof ModelFormPanel) {
            refreshForm();
        }
    }

    /** Redraws the form and preview from the text, for when something they depend on (a texture) changed. */
    void refreshForm() {
        if (form != null) {
            form.load(text.getText());
        }
    }

    @Override
    public void undoEdit() {
        text.undoLastAction();
    }

    @Override
    public void redoEdit() {
        text.redoLastAction();
    }

    private void applyTheme() {
        try (InputStream in = Theme.class.getResourceAsStream("/org/fife/ui/rsyntaxtextarea/themes/dark.xml")) {
            if (in != null) {
                Theme.load(in).apply(text);
            }
        } catch (IOException e) {
            // Keep the default colours.
        }
        EditorTheme.apply(text);
        EditorFonts.install(text);
    }

    private void bind(String key, KeyStroke stroke, Runnable action) {
        text.getInputMap().put(stroke, key);
        text.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    private void edited(boolean typed) {
        revision++;
        diagnose.restart();
        if (form != null && !fromForm) {
            // The form is rebuilt once typing pauses, in runDiagnostics.
            formStale = true;
        }
        if (function && !completing && (typed || popup.visible())) {
            suggest.restart();
        } else {
            popup.hide();
        }
        SwingUtilities.invokeLater(() -> stateChanged.accept(this));
    }

    /** Ids and {@code #tags} a tag file of this registry may list. */
    private List<String> tagCandidates(String registry) {
        List<String> all = new ArrayList<>(game.registryIds(registry));
        game.tagIds(registry).forEach(tag -> all.add("#" + tag));
        return all;
    }

    /** @param field the path of keys leading to the value, such as {@code pools/entries/condition/type} */
    private List<String> suggestionsFor(String field) {
        String[] parts = field.split("/");
        String key = parts[parts.length - 1];
        String parent = parts.length > 1 ? parts[parts.length - 2] : "";
        if (file.toString().replace('\\', '/').contains("/assets/")) {
            if (key.equals("parent") || key.equals("model")) {
                return assets.ids("models");
            }
            if (parent.equals("textures")) {
                return assets.ids("textures");
            }
            if (key.equals("texture")) {
                return textureVariables();
            }
        }
        String registry = switch (key) {
            case "item", "items", "name", "id", "ingredients" -> "minecraft:item";
            case "block", "blocks" -> "minecraft:block";
            case "entity", "entity_type" -> "minecraft:entity_type";
            case "trigger" -> "minecraft:trigger_type";
            case "enchantment", "enchantments" -> "minecraft:enchantment";
            case "effect" -> "minecraft:mob_effect";
            case "type" -> typeRegistry(parent);
            default -> null;
        };
        return registry == null ? List.of() : game.registryIds(registry);
    }

    /** The {@code #name} variables a model file defines, for the faces to point at. */
    private List<String> textureVariables() {
        List<String> names = new ArrayList<>();
        try {
            com.google.gson.JsonElement root = com.google.gson.JsonParser.parseString(text.getText());
            if (root.isJsonObject() && root.getAsJsonObject().has("textures") && root.getAsJsonObject().get("textures").isJsonObject()) {
                root.getAsJsonObject().getAsJsonObject("textures").keySet().forEach(k -> names.add("#" + k));
            }
        } catch (RuntimeException e) {
            // Half-typed JSON: no variables to suggest yet.
        }
        return names;
    }

    /** What a {@code type} field names depends on the object it sits in, or else on the kind of file. */
    private String typeRegistry(String parent) {
        String path = file.toString().replace('\\', '/');
        return switch (parent) {
            case "condition", "conditions" -> "minecraft:loot_condition_type";
            case "modifier", "modifiers" -> "minecraft:loot_function_type";
            case "entries", "children" -> "minecraft:loot_pool_entry_type";
            case "" -> path.contains("/recipe/") ? "minecraft:recipe_serializer"
                    : path.contains("/predicate/") ? "minecraft:loot_condition_type"
                    : path.contains("/item_modifier/") ? "minecraft:loot_function_type" : null;
            default -> null;
        };
    }

    private void runDiagnostics() {
        String source = text.getText();
        if (form != null && formStale) {
            formStale = false;
            form.load(source);
        }
        if (json) {
            var syntax = JsonTools.syntaxError(source);
            show(syntax.map(List::of).orElseGet(List::of));
            String relative = relativePath();
            if (syntax.isEmpty() && relative != null) {
                int asked = revision;
                game.validate(relative, source).whenComplete((messages, failure) -> SwingUtilities.invokeLater(() -> {
                    if (failure != null || asked != revision || messages.isEmpty()) {
                        return;
                    }
                    show(messages.stream().map(message -> Problem.error(0, 0, "The game rejects this: " + message)).toList());
                }));
            }
            return;
        }
        if (!function) {
            return;
        }
        List<Mcfunction.Command> commands = Mcfunction.commands(source);
        List<Problem> lint = Mcfunction.lint(commands);
        // Macro lines are only complete once their variables are filled in, so the game cannot check them.
        List<Mcfunction.Command> checkable = commands.stream()
                .filter(c -> !c.macro() && !c.text().startsWith("/")).toList();
        int asked = revision;
        game.check(checkable.stream().map(Mcfunction.Command::text).toList()).whenComplete((errors, failure) ->
                SwingUtilities.invokeLater(() -> {
                    if (asked != revision) {
                        return;
                    }
                    List<Problem> all = new ArrayList<>(lint);
                    for (int i = 0; errors != null && i < errors.size(); i++) {
                        DatapackGame.Error error = errors.get(i);
                        if (error != null) {
                            int[] at = checkable.get(i).position(error.cursor());
                            all.add(Problem.error(at[0], at[1], error.message()));
                        }
                    }
                    show(all);
                }));
    }

    private final Map<Integer, String> coverageTips = new java.util.HashMap<>();

    /**
     * Paints which commands ran: green for the ones that did, red for the ones that never did. {@code null} clears it.
     *
     * @return a summary such as "3 of 4 commands ran", or why nothing is shown
     */
    String showCoverage(DatapackGame.FunctionStats stats) {
        text.removeAllLineHighlights();
        coverageTips.clear();
        if (!function || stats == null) {
            return null;
        }
        List<Mcfunction.Command> commands = Mcfunction.commands(text.getText());
        if (commands.size() != stats.hits().length) {
            return "Edited since it ran (" + commands.size() + " commands now, " + stats.hits().length + " then). Reload and record again.";
        }
        int ran = 0;
        for (int i = 0; i < commands.size(); i++) {
            int line = commands.get(i).line();
            boolean hit = stats.hits()[i] > 0;
            ran += hit ? 1 : 0;
            coverageTips.put(line, hit ? String.format(java.util.Locale.ROOT, "ran %d times, %.1f \u00B5s each",
                    stats.hits()[i], stats.nanos()[i] / 1e3 / stats.hits()[i]) : "never ran");
            try {
                text.addLineHighlight(line, hit ? new Color(0x2E, 0x7D, 0x32, 60) : new Color(0xC6, 0x28, 0x28, 60));
            } catch (BadLocationException e) {
                // The text changed under us; the next refresh paints again.
            }
        }
        return ran + " of " + commands.size() + " commands ran";
    }

    /** What follows {@code data/<namespace>/} in this file's path, or null for files outside a data folder. */
    private String relativePath() {
        String path = file.toString().replace('\\', '/');
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(".*/data/[^/]+/(.+)$").matcher(path);
        return m.matches() ? m.group(1) : null;
    }

    /** Field names the game's own files use in the object at {@code objectPath}; empty if the game cannot say in time. */
    private List<String> hintsFor(String objectPath, String type) {
        String relative = relativePath();
        if (relative == null) {
            return List.of();
        }
        try {
            return game.fieldHints(relative, objectPath, type).get(2, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return List.of();
        } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
            return List.of();
        }
    }

    private void show(List<Problem> found) {
        problems = found.stream().map(p -> p.in(file.toString())).toList();
        showValidity();
        text.getHighlighter().removeAllHighlights();
        for (Problem problem : problems) {
            try {
                int lineStart = text.getLineStartOffset(Math.min(problem.line(), text.getLineCount() - 1));
                int lineEnd = text.getLineEndOffset(Math.min(problem.line(), text.getLineCount() - 1));
                int from = Math.clamp(lineStart + problem.column(), lineStart, Math.max(lineStart, lineEnd - 2));
                text.getHighlighter().addHighlight(from, Math.max(from, lineEnd - 1),
                        new SquiggleUnderlineHighlightPainter(new Color(0xFF6B68)));
            } catch (BadLocationException e) {
                // The text changed under us; the next pass fixes it.
            }
        }
        stateChanged.accept(this);
    }

    private void showValidity() {
        if (validity == null) {
            return;
        }
        long errors = problems.stream().filter(p -> !p.warning()).count();
        boolean ok = errors == 0;
        validity.setText(ok ? (problems.isEmpty() ? "Valid" : "Valid, " + problems.size() + " warning" + (problems.size() == 1 ? "" : "s"))
                : errors + (errors == 1 ? " problem" : " problems"));
        validity.setForeground(ok ? new Color(0x4FB66A) : new Color(0xFF6B68));
        validity.setIcon(ok ? Icons.of(Icons.Name.CHECK, 14) : Icons.of(Icons.Name.DELETE, 14));
        if (errorPanel != null) {
            errorPanel.setVisible(!problems.isEmpty());
            errorBox.setText(problems.stream().limit(4).map(Problem::message).collect(java.util.stream.Collectors.joining("\n")));
        }
    }

    /** What kind of file this is, from its folder: "Loot table", "Recipe", "Template pool"... */
    private String kindLabel() {
        String path = file.toString().replace('\\', '/');
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:data|assets)/[^/]+/(.+)$").matcher(path);
        if (!m.find()) {
            return "JSON";
        }
        String[] parts = m.group(1).split("/");
        String folder = parts[0].equals("worldgen") && parts.length > 2 ? parts[1] : parts[0];
        if (folder.equals("tags")) {
            return "Tag";
        }
        folder = switch (folder) {
            case "models" -> "model";
            case "lang" -> "language";
            default -> folder;
        };
        String words = folder.replace('_', ' ');
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    /** Above the form: the kind of file, which side of the game it belongs to, whether it is valid, and the view choice. */
    private JComponent documentBar(JSplitPane split, JComponent formView, JComponent textView) {
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(6, 12, 6, 10)));
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        JLabel kind = new JLabel(kindLabel());
        kind.setForeground(Chrome.accent());
        kind.setBorder(BorderFactory.createCompoundBorder(new RoundedLine(Chrome.accent(), 8),
                BorderFactory.createEmptyBorder(2, 10, 2, 10)));
        left.add(kind);
        boolean data = file.toString().replace('\\', '/').contains("/data/");
        JLabel side = new JLabel(data ? "datapack side" : "resource pack side");
        side.setForeground(Chrome.muted());
        left.add(side);
        validity = new JLabel("Valid", Icons.of(Icons.Name.CHECK, 14), SwingConstants.LEADING);
        validity.setIconTextGap(5);
        left.add(validity);

        JPanel views = new JPanel(new FlowLayout(FlowLayout.RIGHT, 2, 0));
        ButtonGroup group = new ButtonGroup();
        JToggleButton formOnly = segment("Form", group, false);
        JToggleButton both = segment("Split", group, true);
        JToggleButton jsonOnly = segment("JSON", group, false);
        Runnable apply = () -> {
            remove(split);
            remove(formView);
            remove(textView);
            if (formOnly.isSelected()) {
                split.setLeftComponent(null);
                split.setRightComponent(null);
                add(formView, BorderLayout.CENTER);
            } else if (jsonOnly.isSelected()) {
                split.setLeftComponent(null);
                split.setRightComponent(null);
                add(textView, BorderLayout.CENTER);
            } else {
                split.setLeftComponent(formView);
                split.setRightComponent(textView);
                add(split, BorderLayout.CENTER);
            }
            revalidate();
            repaint();
        };
        for (JToggleButton b : List.of(formOnly, both, jsonOnly)) {
            b.addActionListener(e -> apply.run());
            views.add(b);
        }
        bar.add(left, BorderLayout.WEST);
        bar.add(views, BorderLayout.EAST);
        return bar;
    }

    private static JToggleButton segment(String label, ButtonGroup group, boolean selected) {
        JToggleButton button = new JToggleButton(label, selected);
        button.setFocusable(false);
        button.putClientProperty("JButton.buttonType", "roundRect");
        group.add(button);
        return button;
    }

    /** The command on the caret's line (continuations joined), or null on a comment or empty line. */
    Mcfunction.Command commandAtCaret() {
        int line = text.getCaretLineNumber();
        int column = text.getCaretOffsetFromLineStart();
        return Mcfunction.commands(text.getText()).stream()
                .filter(c -> c.index(line, column) >= 0).findFirst().orElse(null);
    }

    int caretInCommand(Mcfunction.Command command) {
        return command.index(text.getCaretLineNumber(), text.getCaretOffsetFromLineStart());
    }

    private void requestCompletions() {
        if (!function) {
            return;
        }
        int line = text.getCaretLineNumber();
        int column = text.getCaretOffsetFromLineStart();
        String before;
        try {
            before = text.getText(text.getLineStartOffset(line), column);
        } catch (BadLocationException e) {
            return;
        }
        String command = before.stripLeading();
        if (command.startsWith("#") || command.startsWith("$")) {
            popup.hide();
            return;
        }
        int asked = revision;
        int caret = text.getCaretPosition();
        int offset = caret - command.length();
        game.complete(command, command.length()).whenComplete((found, failure) -> SwingUtilities.invokeLater(() -> {
            if (found == null || asked != revision || caret != text.getCaretPosition()) {
                return;
            }
            popup.show(found.stream()
                    .map(c -> new DatapackGame.Completion(offset + c.start(), offset + c.end(), c.text()))
                    .filter(c -> !command.substring(c.start() - offset).equals(c.text()))
                    .toList());
        }));
    }

    private void insertCompletion(DatapackGame.Completion completion) {
        completing = true;
        text.replaceRange(completion.text(), completion.start(), completion.end());
        completing = false;
    }

    void insert(String value) {
        text.replaceSelection(value);
        text.requestFocusInWindow();
    }

    void goTo(int line, int column) {
        try {
            int row = Math.clamp(line, 0, text.getLineCount() - 1);
            int start = text.getLineStartOffset(row);
            text.setCaretPosition(Math.min(start + Math.max(0, column), text.getDocument().getLength()));
            text.requestFocusInWindow();
        } catch (BadLocationException e) {
            text.setCaretPosition(0);
        }
    }

    /** Goes to a match and selects it ({@code line} and {@code column} count from 0). */
    void goToMatch(int line, int column, int length) {
        try {
            int row = Math.clamp(line, 0, text.getLineCount() - 1);
            int start = Math.min(text.getLineStartOffset(row) + Math.max(0, column), text.getDocument().getLength());
            text.requestFocusInWindow();
            text.select(start, Math.min(start + Math.max(0, length), text.getDocument().getLength()));
        } catch (BadLocationException e) {
            text.setCaretPosition(0);
        }
    }

    /** Replaces the content with what is on disk now. */
    void reloadFrom(String content) {
        saved = content;
        int caret = text.getCaretPosition();
        text.replaceRange(content, 0, text.getDocument().getLength());
        text.setCaretPosition(Math.min(caret, content.length()));
    }

    void markSaved(long modifiedMillis) {
        saved = text.getText();
        modified = modifiedMillis;
        stateChanged.accept(this);
    }

    boolean dirty() {
        return !text.getText().equals(saved);
    }

    Path file() {
        return file;
    }

    void moved(Path to) {
        file = to;
        stateChanged.accept(this);
    }

    boolean isFunction() {
        return function;
    }

    /** True for files that hold JSON. */
    boolean isJson() {
        String name = file.getFileName().toString();
        return name.endsWith(".json") || name.endsWith(".mcmeta");
    }

    /**
     * Rewrites the text as indented JSON, keeping the caret near where it was.
     *
     * @return null when done, else why it could not (the text is left alone)
     */
    String formatJson() {
        String before = text.getText();
        com.google.gson.JsonElement parsed;
        try {
            parsed = com.google.gson.JsonParser.parseString(before);
        } catch (RuntimeException e) {
            return "Not valid JSON yet: " + String.valueOf(e.getMessage()).replaceAll("(?s)\s+", " ");
        }
        String after = me.m0dii.modules.datapack.JsonTools.pretty(parsed);
        if (!after.equals(before)) {
            int caret = Math.min(text.getCaretPosition(), after.length());
            text.replaceRange(after, 0, text.getDocument().getLength());
            text.setCaretPosition(caret);
        }
        return null;
    }

    List<Problem> problems() {
        return problems;
    }

    String title() {
        return (dirty() ? "• " : "") + file.getFileName();
    }

    static long modifiedTime(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return 0;
        }
    }

    /** A one-pixel outline with round corners (the stock line border's rounding is only a few pixels). */
    private record RoundedLine(Color colour, int arc) implements javax.swing.border.Border {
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
