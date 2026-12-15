package me.m0dii.modules.datapack.ui;

import com.formdev.flatlaf.FlatDarkLaf;
import com.formdev.flatlaf.FlatLaf;
import me.m0dii.modules.datapack.DatapackGame;
import me.m0dii.modules.datapack.LogProblems;
import me.m0dii.modules.datapack.Mcfunction;
import me.m0dii.modules.datapack.PackTemplates;
import me.m0dii.modules.datapack.PackWorkspace;
import me.m0dii.modules.datapack.Problem;
import me.m0dii.modules.datapack.Snippets;
import me.m0dii.modules.selectorxray.SelectorText;
import org.fife.ui.rsyntaxtextarea.AbstractTokenMakerFactory;
import org.fife.ui.rsyntaxtextarea.TokenMakerFactory;

import javax.swing.text.JTextComponent;
import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The datapack editor window: project tree, tabbed editors, and problems, output and watch panels. */
public final class IdeWindow {
    private static final Pattern OBJECTIVE = Pattern.compile(
            "scoreboard (?:objectives (?:add|remove|setdisplay \\S+)|players (?:set|add|remove|reset|get|enable) \\S+) ([\\w.+-]+)"
                    + "|score \\S+ ([\\w.+-]+) (?:matches|<|<=|=|>=|>)");
    private static final Pattern STORAGE = Pattern.compile("storage ([a-z0-9_.-]+:[a-z0-9_./-]+)");

    private static IdeWindow open;
    private static volatile boolean used;

    private final DatapackGame game;
    private final PackWorkspace workspace;
    private final PackWorkspace resources;
    private final ProjectTree resourceTree;
    private final JTabbedPane trees = new JTabbedPane();
    private final JFrame frame;
    private final ProjectTree tree;
    private final EditorPanes editors = new EditorPanes(this::closeTab, this::editorSelectionChanged);
    private final JPanel center = new JPanel(new CardLayout());
    private final DefaultTableModel problemModel = readOnly("Problem", "File", "Line");
    private final DefaultTableModel watchModel = readOnly("Source", "Key", "Value");
    private final JTextArea output = new JTextArea();
    private final JTabbedPane bottom = new JTabbedPane();
    private final JLabel status = new JLabel(" ");
    private ProfilePanel profilePanel;
    private DialogGraphPanel dialogGraph;
    private SearchPanel searchPanel;
    private JSplitPane rightSplit;
    private final Map<String, Path> dialogFiles = new HashMap<>();
    private JButton drawButton;
    private JButton snippetsButton;
    private final CardLayout sideCards = new CardLayout();
    private final JPanel side = new JPanel(sideCards);
    private final ButtonGroup railGroup = new ButtonGroup();
    private final Map<String, JToggleButton> rail = new java.util.LinkedHashMap<>();
    private JPanel toolButtons;
    private JButton packPill;
    private final JLabel packKind = new JLabel();
    private boolean drawing;
    private final Map<String, String> sourceNames = new HashMap<>();
    private final Map<String, java.awt.image.BufferedImage> liveTextures = new java.util.concurrent.ConcurrentHashMap<>();
    private final AssetSource assets = new AssetSource() {
        @Override
        public String modelText(String id) {
            int colon = id.indexOf(':');
            String namespace = id.substring(0, colon);
            String path = id.substring(colon + 1);
            try {
                for (Path pack : resources.packs()) {
                    Path file = pack.resolve("assets").resolve(namespace).resolve("models").resolve(path + ".json");
                    if (Files.isRegularFile(file)) {
                        return resources.read(file);
                    }
                }
            } catch (IOException e) {
                // Fall through to the game's own copy.
            }
            try {
                return new String(game.assetBytes("models", id, ".json").join(), java.nio.charset.StandardCharsets.UTF_8);
            } catch (RuntimeException e) {
                return null;
            }
        }

        @Override
        public java.awt.image.BufferedImage texture(String id) {
            int colon = id.indexOf(':');
            String namespace = id.substring(0, colon);
            String path = id.substring(colon + 1);
            // A texture being painted shows in model previews before it is saved.
            java.awt.image.BufferedImage live = liveTextures.get(id);
            if (live != null) {
                return live;
            }
            try {
                for (Path pack : resources.packs()) {
                    Path file = pack.resolve("assets").resolve(namespace).resolve("textures").resolve(path + ".png");
                    if (Files.isRegularFile(file)) {
                        return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(resources.readBytes(file)));
                    }
                }
                return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(game.assetBytes("textures", id, ".png").join()));
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }

        private final Map<String, String> gameText = new java.util.concurrent.ConcurrentHashMap<>();
        private final Map<String, java.awt.image.BufferedImage> icons = new java.util.concurrent.ConcurrentHashMap<>();

        /** A text file of an asset id from the resource packs being edited, else the game's. */
        private String assetText(String folder, String id, String extension) {
            int colon = id.indexOf(':');
            String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
            String path = colon < 0 ? id : id.substring(colon + 1);
            try {
                for (Path pack : resources.packs()) {
                    Path file = pack.resolve("assets").resolve(namespace).resolve(folder).resolve(path + extension);
                    if (Files.isRegularFile(file)) {
                        return resources.read(file);
                    }
                }
            } catch (IOException e) {
                // Ask the game.
            }
            String key = folder + "|" + namespace + ":" + path + extension;
            String cached = gameText.get(key);
            if (cached != null) {
                return cached.isEmpty() ? null : cached;
            }
            try {
                String text = new String(game.assetBytes(folder, namespace + ":" + path, extension).join(), java.nio.charset.StandardCharsets.UTF_8);
                gameText.put(key, text);
                return text;
            } catch (RuntimeException e) {
                gameText.put(key, "");
                return null;
            }
        }

        @Override
        public String textureMeta(String id) {
            return assetText("textures", id, ".png.mcmeta");
        }

        @Override
        public List<String> fontIds() {
            List<String> ids = new ArrayList<>();
            try {
                for (Path pack : resources.packs()) {
                    Path fonts = pack.resolve("assets");
                    if (!Files.isDirectory(fonts)) {
                        continue;
                    }
                    try (Stream<Path> walk = Files.walk(fonts)) {
                        for (Path file : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                            Path relative = fonts.relativize(file);
                            if (relative.getNameCount() > 2 && relative.getName(1).toString().equals("font")) {
                                String id = PackWorkspace.resourceId(pack, file);
                                if (id != null && !id.contains("include/")) {
                                    ids.add(id);
                                }
                            }
                        }
                    }
                }
            } catch (IOException e) {
                // Whatever was found is still useful.
            }
            return ids;
        }

        @Override
        public String fontText(String id) {
            return assetText("font", id, ".json");
        }

        @Override
        public java.awt.image.BufferedImage itemIcon(String id) {
            String full = id.contains(":") ? id : "minecraft:" + id;
            java.awt.image.BufferedImage cached = icons.get(full);
            if (cached != null) {
                return cached;
            }
            String namespace = full.substring(0, full.indexOf(':'));
            String path = full.substring(full.indexOf(':') + 1);
            for (String candidate : new String[]{namespace + ":item/" + path, namespace + ":block/" + path}) {
                java.awt.image.BufferedImage found = texture(candidate);
                if (found != null) {
                    icons.put(full, found);
                    return found;
                }
            }
            try {
                byte[] png = game.icon(full);
                if (png != null) {
                    java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
                    if (image != null) {
                        icons.put(full, image);
                        return image;
                    }
                }
            } catch (IOException | RuntimeException e) {
                // No picture for it.
            }
            return null;
        }

        private final Map<String, Boolean> gameTextures = new java.util.concurrent.ConcurrentHashMap<>();
        private final Map<String, java.util.Optional<me.m0dii.modules.datapack.TemplatePool>> pools = new java.util.concurrent.ConcurrentHashMap<>();
        private final Map<String, java.util.Optional<me.m0dii.modules.datapack.Structure>> structures = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public boolean hasTexture(String id) {
            int colon = id.indexOf(':');
            String namespace = id.substring(0, colon);
            String path = id.substring(colon + 1);
            try {
                for (Path pack : resources.packs()) {
                    if (Files.isRegularFile(pack.resolve("assets").resolve(namespace).resolve("textures").resolve(path + ".png"))) {
                        return true;
                    }
                }
            } catch (IOException e) {
                // Ask the game.
            }
            return gameTextures.computeIfAbsent(id, key -> {
                try {
                    game.assetBytes("textures", key, ".png").join();
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            });
        }

        /** The file of a data id in the datapacks being edited, or null. */
        private Path dataFile(String id, String folder, String extension) {
            int colon = id.indexOf(':');
            String namespace = colon < 0 ? "minecraft" : id.substring(0, colon);
            String path = colon < 0 ? id : id.substring(colon + 1);
            try {
                for (Path pack : workspace.packs()) {
                    Path file = pack.resolve("data").resolve(namespace).resolve(folder).resolve(path + extension);
                    if (Files.isRegularFile(file)) {
                        return file;
                    }
                }
            } catch (IOException e) {
                // Ask the game.
            }
            return null;
        }

        @Override
        public me.m0dii.modules.datapack.TemplatePool pool(String id) {
            try {
                Path file = dataFile(id, "worldgen/template_pool", ".json");
                if (file != null) {
                    return me.m0dii.modules.datapack.TemplatePool.parse(workspace.read(file));
                }
                return pools.computeIfAbsent(id, key -> {
                    try {
                        return java.util.Optional.of(me.m0dii.modules.datapack.TemplatePool.parse(game.dataText("worldgen/template_pool", key).join()));
                    } catch (RuntimeException e) {
                        return java.util.Optional.empty();
                    }
                }).orElse(null);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }

        @Override
        public me.m0dii.modules.datapack.Structure structure(String id) {
            try {
                Path file = dataFile(id, "structure", ".nbt");
                if (file != null) {
                    return me.m0dii.modules.datapack.Structure.of(me.m0dii.modules.datapack.nbt.NbtIo.read(workspace.readBytes(file)).root());
                }
                return structures.computeIfAbsent(id, key -> {
                    try {
                        return java.util.Optional.of(me.m0dii.modules.datapack.Structure.of(
                                me.m0dii.modules.datapack.nbt.NbtIo.read(game.dataBytes("structure", key, ".nbt").join()).root()));
                    } catch (IOException | RuntimeException e) {
                        return java.util.Optional.empty();
                    }
                }).orElse(null);
            } catch (IOException | RuntimeException e) {
                return null;
            }
        }

        private final Map<String, List<String>> gameIds = new java.util.concurrent.ConcurrentHashMap<>();

        @Override
        public List<String> ids(String kind) {
            String extension = kind.equals("textures") ? ".png" : ".json";
            java.util.LinkedHashSet<String> all = new java.util.LinkedHashSet<>();
            try {
                for (Path pack : resources.packs()) {
                    Path assetsDir = pack.resolve("assets");
                    if (!Files.isDirectory(assetsDir)) {
                        continue;
                    }
                    try (Stream<Path> walk = Files.walk(assetsDir)) {
                        for (Path file : walk.filter(f -> f.toString().endsWith(extension)).toList()) {
                            Path relative = assetsDir.relativize(file);
                            if (relative.getNameCount() > 2 && relative.getName(1).toString().equals(kind)) {
                                String id = PackWorkspace.resourceId(pack, file);
                                if (id != null) {
                                    all.add(id);
                                }
                            }
                        }
                    }
                }
            } catch (IOException e) {
                // The game's own list below still helps.
            }
            all.addAll(gameIds.computeIfAbsent(kind, key -> {
                try {
                    return game.assetIds(key, extension).join();
                } catch (RuntimeException e) {
                    return List.of();
                }
            }));
            return new ArrayList<>(all);
        }

        @Override
        public int blockColour(String state) {
            return BlockColours.of(game, state);
        }
    };
    private final JTextField selectorField = new JTextField(22);
    private final Timer watchTimer;
    private List<Problem> shownProblems = List.of();
    private List<Problem> reloadProblems = List.of();
    private List<Problem> assetProblems = List.of();
    private boolean reloading;

    /** Opens the window, or brings it forward. Must be called on the Swing event thread. */
    public static IdeWindow show(DatapackGame game) {
        if (open != null && open.workspace.root().equals(game.datapacksDir().toAbsolutePath().normalize())) {
            open.frame.setExtendedState(open.frame.getExtendedState() & ~Frame.ICONIFIED);
            open.frame.setVisible(true);
            open.frame.toFront();
            return open;
        }
        if (open != null) {
            // Another world: the old window stays until its files are saved or given up.
            if (!open.close()) {
                return open;
            }
        }
        // Before the constructor: its field initialisers already create components.
        used = true;
        installLookAndFeel();
        open = new IdeWindow(game);
        open.frame.setVisible(true);
        return open;
    }

    /**
     * For when the game closes: disposes every window so that Java can exit, without asking anything. Unsaved text
     * is kept next to its file as {@code <name>.unsaved}. Safe to call from any thread, and if nothing was opened.
     */
    public static void shutdown() {
        if (!used) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            if (open != null) {
                open.backUpUnsaved();
                open.watchTimer.stop();
                open = null;
            }
            for (Window window : Window.getWindows()) {
                stopBlinking(window);
                window.dispose();
            }
        });
    }

    /**
     * A blinking caret is a repeating timer that can outlive its disposed window, and AWT only lets Java exit once
     * the event queue has been quiet for a second.
     */
    private static void stopBlinking(Component component) {
        if (component instanceof JTextComponent text && text.getCaret() != null) {
            text.getCaret().setBlinkRate(0);
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                stopBlinking(child);
            }
        }
    }

    private void backUpUnsaved() {
        for (EditorTab tab : tabs()) {
            if (!tab.dirty()) {
                continue;
            }
            Path backup = tab.file().resolveSibling(tab.file().getFileName() + ".unsaved");
            try {
                ws(backup).write(backup, tab.text.getText());
            } catch (IOException e) {
                System.err.println("Datapack editor: could not keep unsaved text in " + backup + ": " + e);
            }
        }
    }

    public static void installLookAndFeel() {
        // The Swing thread knows nothing about the mod loader's class loader, which holds the toolkit's classes.
        ClassLoader loader = IdeWindow.class.getClassLoader();
        Thread.currentThread().setContextClassLoader(loader);
        UIManager.put("ClassLoader", loader);
        FlatLaf.setGlobalExtraDefaults(Map.ofEntries(
                Map.entry("@accentColor", "#4FB66A"),
                Map.entry("@background", "#20232A"),
                Map.entry("Button.arc", "6"),
                Map.entry("Component.arc", "6"),
                Map.entry("TextComponent.arc", "6"),
                Map.entry("CheckBox.arc", "4"),
                Map.entry("ScrollBar.thumbArc", "999"),
                Map.entry("ScrollBar.trackArc", "999"),
                Map.entry("ScrollBar.thumbInsets", "2,2,2,2"),
                Map.entry("ScrollBar.width", "12"),
                Map.entry("TabbedPane.tabType", "underlined"),
                Map.entry("TabbedPane.tabHeight", "32"),
                Map.entry("TabbedPane.showTabSeparators", "false"),
                Map.entry("Tree.rowHeight", "24"),
                Map.entry("Table.rowHeight", "24"),
                Map.entry("Table.showHorizontalLines", "true"),
                Map.entry("Table.intercellSpacing", "0,1"),
                Map.entry("List.selectionArc", "6"),
                Map.entry("Tree.selectionArc", "6"),
                Map.entry("SplitPaneDivider.gripColor", "#6B7385"),
                Map.entry("SplitPaneDivider.style", "grip"),
                Map.entry("SplitPane.dividerSize", "8"),
                Map.entry("TabbedPane.underlineHeight", "2"),
                Map.entry("TabbedPane.tabInsets", "4,12,4,8"),
                Map.entry("TabbedPane.hoverColor", "#2A2E37"),
                Map.entry("TabbedPane.contentSeparatorHeight", "1"),
                Map.entry("Tree.paintLines", "false"),
                Map.entry("Tree.indent", "14"),
                Map.entry("PopupMenu.borderCornerRadius", "8"),
                Map.entry("MenuItem.selectionArc", "6"),
                Map.entry("MenuItem.margin", "3,8,3,8"),
                Map.entry("Popup.dropShadowPainted", "true"),
                Map.entry("TableHeader.height", "26"),
                Map.entry("Separator.stripeWidth", "1"),
                Map.entry("ToolBar.separatorWidth", "10"),
                Map.entry("ProgressBar.arc", "999"),
                Map.entry("ToolTip.border", "4,8,4,8"),
                Map.entry("ToolBar.borderMargins", "4,6,4,6")));
        FlatDarkLaf.setup();
        UIManager.getDefaults().put("ClassLoader", loader);
        AbstractTokenMakerFactory factory = (AbstractTokenMakerFactory) TokenMakerFactory.getDefaultInstance();
        factory.putMapping("text/mcfunction", McfunctionTokenMaker.class.getName(), McfunctionTokenMaker.class.getClassLoader());
    }

    private IdeWindow(DatapackGame game) {
        this.game = game;
        this.workspace = new PackWorkspace(game.datapacksDir());
        this.resources = new PackWorkspace(game.resourcePacksDir());
        if (game.remote()) {
            // The datapacks are a copy of the server's: changes go back to it a moment after they are made.
            workspace.onChange(game::filesChanged);
            game.onSyncNotice(text -> SwingUtilities.invokeLater(() -> status.setText(text)));
        }
        frame = new JFrame("M0 Datapack Editor — " + game.worldName());
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                close();
            }

            @Override
            public void windowActivated(WindowEvent e) {
                checkExternalChanges();
                refreshPreviewsSoon();
                pullSoon();
            }
        });

        tree = new ProjectTree(workspace, this::openFile, this::treeMenu);
        resourceTree = new ProjectTree(resources, this::openFile, this::treeMenu);
        tree.setActions(treeActions());
        resourceTree.setActions(treeActions());
        frame.setJMenuBar(menuBar());
        trees.addTab("Datapacks", new JScrollPane(tree));
        trees.addTab("Resource packs", new JScrollPane(resourceTree));
        trees.putClientProperty("JTabbedPane.trailingComponent", treeButtons());
        center.add(welcome(), "welcome");
        center.add(editors, "editors");

        JTable problems = new JTable(problemModel);
        problems.getColumnModel().getColumn(0).setPreferredWidth(600);
        problems.getColumnModel().getColumn(2).setMaxWidth(60);
        problems.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                int row = problems.rowAtPoint(e.getPoint());
                if (row >= 0 && row < shownProblems.size()) {
                    jump(shownProblems.get(row));
                }
            }
        });
        output.setEditable(false);
        output.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        bottom.addTab("Problems", new JScrollPane(problems));
        bottom.addTab("Output", new JScrollPane(output));
        bottom.addTab("Watch", new JScrollPane(new JTable(watchModel)));
        side.add(Chrome.titled("Registries", registryTab()), "Registries");
        side.add(Chrome.titled("Game Data", new GameDataPanel(game, this::insertText, this::createFrom, this::copyAsset, this::copyData)), "Game Data");
        profilePanel = new ProfilePanel(game, this::applyCoverage, this::openFunction);
        bottom.addTab("Profile", profilePanel);
        dialogGraph = new DialogGraphPanel(this::openDialog, () -> refreshDialogGraph(null));
        searchPanel = new SearchPanel(searchHost());
        side.add(Chrome.titled("Search", searchPanel), "Search");
        bottom.addTab("Dialogs", dialogGraph);
        bottom.addChangeListener(e -> {
            if (bottom.getSelectedComponent() == dialogGraph) {
                // The map needs room: share the height instead of the usual strip at the bottom.
                if (rightSplit != null && rightSplit.getHeight() > 0 && rightSplit.getDividerLocation() > rightSplit.getHeight() * 0.45) {
                    rightSplit.setDividerLocation(0.4);
                }
                refreshDialogGraph(null);
            }
        });
        bottom.addTab("Scores", new ScoresPanel(game, new ScoresPanel.Sources() {
            @Override
            public String describe(String source) {
                return describeSource(source);
            }

            @Override
            public void open(String source) {
                openSource(source);
            }
        }));
        new Timer(3000, e -> sourceNames.clear()).start();

        JSplitPane right = new JSplitPane(JSplitPane.VERTICAL_SPLIT, center, bottom);
        rightSplit = right;
        right.setResizeWeight(0.75);
        right.setDividerLocation(500);
        SplitMemory.remember(right, "window.bottom");
        side.setMinimumSize(new Dimension(80, 0));
        side.add(trees, "Files");
        sideCards.show(side, "Files");
        JSplitPane main = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, side, right);
        main.setDividerLocation(280);
        SplitMemory.remember(main, "window.tree");

        status.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(4, 10, 4, 10)));
        status.setForeground(UIManager.getColor("Label.disabledForeground"));
        frame.add(header(), BorderLayout.NORTH);
        JPanel body = new JPanel(new BorderLayout());
        body.add(activityRail(), BorderLayout.WEST);
        body.add(main, BorderLayout.CENTER);
        frame.add(body, BorderLayout.CENTER);
        frame.add(status, BorderLayout.SOUTH);
        frame.setSize(1280, 780);
        frame.setLocationByPlatform(true);

        watchTimer = new Timer(1000, e -> refreshWatch());
        watchTimer.start();
        status.setText(workspace.root().toString());
    }

    /** Selects a tab of the bottom panel by its title, for screenshots and tests. */
    public void showBottomTab(String title) {
        if (rail.containsKey(title)) {
            showSide(title);
            return;
        }
        int index = bottom.indexOfTab(title);
        if (index >= 0) {
            bottom.setSelectedIndex(index);
        }
    }

    /** Paints the whole window into an image, without needing it to be on screen. */
    public java.awt.image.BufferedImage snapshot() {
        frame.getContentPane().validate();
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(
                Math.max(1, frame.getContentPane().getWidth()), Math.max(1, frame.getContentPane().getHeight()),
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.awt.Graphics2D g = image.createGraphics();
        frame.getContentPane().paint(g);
        g.dispose();
        return image;
    }

    public JFrame frame() {
        return frame;
    }

    /** The editor's side panels, chosen on the activity rail on the left. */
    private JComponent activityRail() {
        JPanel bar = new JPanel();
        bar.setLayout(new BoxLayout(bar, BoxLayout.Y_AXIS));
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, UIManager.getColor("Component.borderColor")));
        bar.setPreferredSize(new Dimension(44, 10));
        bar.setBackground(UIManager.getColor("Panel.background"));
        addRail(bar, "Files", Icons.Name.FOLDER, "Datapacks and resource packs");
        addRail(bar, "Search", Icons.Name.SEARCH, "Find in files (Ctrl+Shift+F)");
        addRail(bar, "Registries", Icons.Name.DATABASE, "Browse the game's registries and tags");
        addRail(bar, "Game Data", Icons.Name.LAYERS, "The game's own recipes, loot tables, models and more");
        bar.add(Box.createVerticalGlue());
        rail.get("Files").setSelected(true);
        return bar;
    }

    private void addRail(JPanel bar, String name, Icons.Name icon, String tip) {
        JToggleButton button = Chrome.railButton(icon, tip, railGroup, () -> showSide(name));
        rail.put(name, button);
        bar.add(button);
    }

    /** Shows one of the side panels and marks its rail button. */
    private void showSide(String name) {
        JToggleButton button = rail.get(name);
        if (button != null) {
            button.setSelected(true);
        }
        sideCards.show(side, name);
    }

    /** The name of the pack the open file belongs to, or the first one in the selected tree. */
    private String currentPackName() {
        try {
            EditorTab tab = current();
            if (tab != null) {
                for (PackWorkspace space : List.of(workspace, resources)) {
                    for (Path pack : space.packs()) {
                        if (tab.file().toAbsolutePath().normalize().startsWith(pack.toAbsolutePath().normalize())) {
                            packKind.setText(space == resources ? "Resource pack" : "Datapack");
                            return pack.getFileName().toString();
                        }
                    }
                }
            }
            PackWorkspace space = activeWorkspace();
            List<Path> packs = space.packs();
            packKind.setText(space == resources ? "Resource pack" : "Datapack");
            return packs.isEmpty() ? "No pack" : packs.getFirst().getFileName().toString();
        } catch (IOException | RuntimeException e) {
            return "No pack";
        }
    }

    private void refreshPackPill() {
        if (packPill != null) {
            packPill.setText(currentPackName());
            packPill.setToolTipText(packKind.getText());
        }
    }

    private void showPackMenu() {
        JPopupMenu menu = new JPopupMenu();
        try {
            for (PackWorkspace space : List.of(workspace, resources)) {
                String kind = space == resources ? "Resource pack" : "Datapack";
                for (Path pack : space.packs()) {
                    JMenuItem item = new JMenuItem(pack.getFileName() + "   " + kind, Icons.of(Icons.Name.PACK));
                    item.addActionListener(e -> {
                        trees.setSelectedIndex(space == resources ? 1 : 0);
                        showSide("Files");
                        (space == resources ? resourceTree : tree).reveal(pack);
                        refreshPackPill();
                    });
                    menu.add(item);
                }
            }
        } catch (IOException e) {
            menu.add(new JMenuItem("Could not list packs")).setEnabled(false);
        }
        menu.addSeparator();
        JMenuItem create = new JMenuItem("New pack…", Icons.of(Icons.Name.NEW_PACK));
        create.addActionListener(e -> newPack());
        menu.add(create);
        JMenuItem imports = new JMenuItem("Import files…", Icons.of(Icons.Name.IMPORT));
        imports.addActionListener(e -> importPack());
        menu.add(imports);
        menu.show(packPill, 0, packPill.getHeight() + 2);
    }

    /** The header: the pack picker, New Content, and on the right Save, Reload and the other tools. */
    private JComponent header() {
        toolButtons = (JPanel) toolbar();
        JPanel bar = new JPanel(new BorderLayout());
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIManager.getColor("Component.borderColor")),
                BorderFactory.createEmptyBorder(8, 10, 8, 12)));

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        left.setBorder(BorderFactory.createEmptyBorder(0, -8, 0, 0));
        packKind.setForeground(Chrome.muted());
        packPill = Chrome.pill("", Icons.of(Icons.Name.PACK), false);
        packPill.setHorizontalTextPosition(SwingConstants.TRAILING);
        packPill.addActionListener(e -> showPackMenu());
        left.add(packPill);
        refreshPackPill();
        JButton newContent = Chrome.pill("New Content", Icons.of(Icons.Name.NEW_FILE), true);
        newContent.setToolTipText("Add a function, recipe, loot table, ... from a template (Ctrl+N)");
        newContent.addActionListener(e -> newContent());
        left.add(newContent);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        right.add(headerAction("Save", Icons.Name.SAVE));
        right.add(headerAction("Reload", Icons.Name.RELOAD));
        JButton tools = Chrome.pill("Tools", Icons.of(Icons.Name.TOOLS), false);
        tools.addActionListener(e -> showToolsMenu(tools));
        right.add(tools);
        bar.add(left, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private JButton headerAction(String label, Icons.Name icon) {
        JButton hidden = toolButton(label);
        JButton button = Chrome.pill(label, Icons.of(icon), false);
        button.setToolTipText(hidden == null ? label : hidden.getToolTipText());
        button.addActionListener(e -> {
            if (hidden != null) {
                hidden.doClick(0);
            }
        });
        return button;
    }

    private JButton toolButton(String label) {
        for (Component c : toolButtons.getComponents()) {
            if (c instanceof JButton b && label.equals(b.getText())) {
                return b;
            }
        }
        return null;
    }

    private void showToolsMenu(Component anchor) {
        JPopupMenu menu = new JPopupMenu();
        for (String label : List.of("Run Line", "Format JSON", "Roll Loot", "Check Assets", "Snippets", "Insert Target", "Import…")) {
            JButton source = toolButton(label);
            if (source == null) {
                continue;
            }
            JMenuItem item = new JMenuItem(label, source.getIcon());
            item.setToolTipText(source.getToolTipText());
            item.addActionListener(e -> source.doClick(0));
            menu.add(item);
        }
        menu.addSeparator();
        JPanel xray = new JPanel(new BorderLayout(6, 0));
        xray.setBorder(BorderFactory.createEmptyBorder(6, 10, 8, 10));
        JLabel title = new JLabel("Selector X-ray");
        title.setForeground(Chrome.muted());
        xray.add(title, BorderLayout.NORTH);
        JPanel row = new JPanel(new BorderLayout(6, 0));
        row.setBorder(BorderFactory.createEmptyBorder(4, 0, 0, 0));
        row.add(selectorField, BorderLayout.CENTER);
        row.add(drawButton, BorderLayout.EAST);
        xray.add(row, BorderLayout.CENTER);
        menu.add(xray);
        menu.show(anchor, anchor.getWidth() - menu.getPreferredSize().width, anchor.getHeight() + 2);
    }

    private JComponent toolbar() {
        JPanel bar = new JPanel(new WrapLayout(FlowLayout.LEFT, 2, 2));
        bar.addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override
            public void componentResized(java.awt.event.ComponentEvent e) {
                // The wrapped height depends on the width, so the parent must re-measure.
                SwingUtilities.invokeLater(() -> {
                    if (bar.getParent() != null) {
                        bar.getParent().revalidate();
                    }
                });
            }
        });
        button(bar, "New Pack", "Create a datapack in this world", null, this::newPack);
        button(bar, "New Content", "Add a function, recipe, loot table, ... from a template", ctrl(KeyEvent.VK_N), this::newContent);
        bar.add(divider());
        button(bar, "Save", "Save this file (Ctrl+S)", ctrl(KeyEvent.VK_S), this::saveCurrent);
        button(bar, "Reload", "Save everything and reload: data packs, or the resource pack when you are working in one (F5)", KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), this::reload);
        bar.add(divider());
        button(bar, "Run Line", "Run the command on this line as you (Ctrl+Enter)", ctrl(KeyEvent.VK_ENTER), this::runLine);
        button(bar, "Import…", "Copy files from another pack, a zip or a mod jar into yours", null, this::importPack);
        button(bar, "Check Assets", "Find models and textures that your resource packs point at but nobody has", null, this::checkAssets);
        button(bar, "Format JSON", "Indent this JSON file neatly (Ctrl+Alt+L)", ctrl(KeyEvent.VK_L, InputEvent.ALT_DOWN_MASK), this::formatJson);
        button(bar, "Roll Loot", "Roll the open loot table many times and see what it gives", null, this::rollLoot);
        button(bar, "Snippets", "Insert a timer, cooldown or other ready-made piece of code", null, this::showSnippets);
        button(bar, "Insert Target", "Paste the position, block or entity under your crosshair (Ctrl+I)", ctrl(KeyEvent.VK_I), this::insertCrosshair);
        selectorField.putClientProperty("JTextField.placeholderText", "@e[type=zombie,distance=..10]");
        selectorField.setMaximumSize(selectorField.getPreferredSize());
        selectorField.addActionListener(e -> xray(selectorField.getText()));
        bar.add(selectorField);
        button(bar, "Draw in-game", "Outline what the selector matches in the world, with why the others fail. Click again to stop.", null, this::toggleDrawing);
        drawButton = (JButton) bar.getComponent(bar.getComponentCount() - 1);
        KeyStroke drawKey = ctrl(KeyEvent.VK_E);
        frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(drawKey, "m0.draw");
        frame.getRootPane().getActionMap().put("m0.draw", new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                xrayFromEditor();
            }
        });
        return bar;
    }

    private static JComponent divider() {
        JSeparator sep = new JSeparator(SwingConstants.VERTICAL);
        sep.setPreferredSize(new Dimension(6, 22));
        return sep;
    }

    private static KeyStroke ctrl(int key) {
        int mask = System.getProperty("os.name", "").startsWith("Mac") ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        return KeyStroke.getKeyStroke(key, mask);
    }

    private void button(Container bar, String label, String tip, KeyStroke stroke, Runnable action) {
        JButton button = new JButton(label);
        Icons.Name icon = switch (label) {
            case "New Pack" -> Icons.Name.NEW_PACK;
            case "New Content" -> Icons.Name.NEW_FILE;
            case "Save" -> Icons.Name.SAVE;
            case "Reload" -> Icons.Name.RELOAD;
            case "Run Line" -> Icons.Name.RUN;
            case "Import…" -> Icons.Name.IMPORT;
            case "Check Assets" -> Icons.Name.CHECK;
            case "Snippets" -> Icons.Name.SNIPPET;
            case "Format JSON" -> Icons.Name.RENAME;
            case "Roll Loot" -> Icons.Name.RUN;
            case "Insert Target" -> Icons.Name.TARGET;
            case "Draw in-game" -> Icons.Name.DRAW;
            default -> null;
        };
        if (icon != null) {
            button.setIcon(Icons.of(icon));
            button.setIconTextGap(5);
        }
        if (label.equals("Snippets")) {
            snippetsButton = button;
        }
        button.setToolTipText(tip);
        button.setFocusable(false);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.addActionListener(e -> action.run());
        bar.add(button);
        if (stroke != null) {
            frame.getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(stroke, label);
            frame.getRootPane().getActionMap().put(label, new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent e) {
                    action.run();
                }
            });
        }
    }

    private JComponent welcome() {
        JPanel panel = new JPanel(new GridBagLayout());
        JPanel column = new JPanel();
        column.setLayout(new BoxLayout(column, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("Pack Editor");
        title.setFont(title.getFont().deriveFont(Font.BOLD, 26f));
        title.setForeground(Chrome.accent());
        title.setAlignmentX(Component.CENTER_ALIGNMENT);
        JLabel sub = new JLabel("Datapacks and resource packs, checked by the game itself.");
        sub.setForeground(Chrome.muted());
        sub.setAlignmentX(Component.CENTER_ALIGNMENT);
        column.add(title);
        column.add(Box.createVerticalStrut(4));
        column.add(sub);
        column.add(Box.createVerticalStrut(18));

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.CENTER, 8, 0));
        JButton content = Chrome.pill("New Content", Icons.of(Icons.Name.NEW_FILE), true);
        content.addActionListener(e -> newContent());
        JButton pack = Chrome.pill("New Pack", Icons.of(Icons.Name.NEW_PACK), false);
        pack.addActionListener(e -> newPack());
        JButton imports = Chrome.pill("Import…", Icons.of(Icons.Name.IMPORT), false);
        imports.addActionListener(e -> importPack());
        actions.add(content);
        actions.add(pack);
        actions.add(imports);
        actions.setAlignmentX(Component.CENTER_ALIGNMENT);
        column.add(actions);
        column.add(Box.createVerticalStrut(22));

        String[][] keys = {
                {"Ctrl+Space", "complete"}, {"F5", "save and reload"}, {"Ctrl+Enter", "run the line"},
                {"Ctrl+E", "draw a selector in the game"}, {"Ctrl+I", "insert your crosshair target"},
                {"Ctrl+Shift+F", "find in files"}, {"F1", "all shortcuts"}};
        JPanel grid = new JPanel(new GridLayout(0, 2, 24, 6));
        grid.setAlignmentX(Component.CENTER_ALIGNMENT);
        for (String[] key : keys) {
            JLabel k = new JLabel(key[0]);
            k.setFont(k.getFont().deriveFont(Font.BOLD));
            k.setHorizontalAlignment(SwingConstants.RIGHT);
            JLabel what = new JLabel(key[1]);
            what.setForeground(Chrome.muted());
            grid.add(k);
            grid.add(what);
        }
        column.add(grid);
        panel.add(column);
        return panel;
    }

    // ---- files ----

    /** The registry browser; built lazily-safe, since a closed world has no registries to list. */
    private JComponent registryTab() {
        try {
            return new RegistryBrowserPanel(game, this::insertText, this::createFrom);
        } catch (RuntimeException e) {
            return new JLabel("Registries are unavailable: " + e.getMessage());
        }
    }

    private void insertText(String id) {
        EditorTab tab = current();
        if (tab != null) {
            tab.text.replaceSelection(id);
            tab.text.requestFocusInWindow();
        }
    }

    /** Copies game data (or a registry entry) into a pack the user picks, then opens the new file. */
    private void createFrom(String folder, String id, String text, String extension) {
        List<Path> packs;
        try {
            packs = workspace.packs();
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        if (packs.isEmpty()) {
            error("Create a pack first (New Pack).");
            return;
        }
        Path selected = activeTree().selected() != null ? activeTree().selected() : current() != null ? current().file() : null;
        CreateFromDialog.ask(frame, packs, packOf(selected), IdeWindow::namespaceOf, folder, id, extension)
                .ifPresent(result -> {
                    try {
                        List<Path> changed = workspace.apply(result.pack(), Map.of(result.relativePath(), text));
                        checkExternalChanges();
                        if (!changed.isEmpty()) {
                            openFile(changed.getFirst());
                            reveal(changed.getFirst());
                            status.setText("Created " + result.relativePath() + ". Reload (F5) to load it.");
                        }
                    } catch (IOException e) {
                        error(e.getMessage());
                    }
                });
    }

    /** Copies a client file (a texture, a model...) into a resource pack the user picks, then opens it. */
    private void copyAsset(String folder, String id, byte[] data, String extension) {
        List<Path> packs;
        try {
            packs = resources.packs();
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        if (packs.isEmpty()) {
            error("Create a resource pack first (Resource packs tab, New Pack).");
            return;
        }
        Path selected = activeTree().selected() != null ? activeTree().selected() : null;
        CreateFromDialog.ask(frame, packs, packOf(selected), IdeWindow::namespaceOf, folder, id, extension, "assets")
                .ifPresent(result -> {
                    try {
                        Path target = resources.resolve(result.pack().resolve(result.relativePath()));
                        if (Files.exists(target)) {
                            error(result.relativePath() + " already exists.");
                            return;
                        }
                        resources.writeBytes(target, data);
                        refreshTrees();
                        openFile(target);
                        reveal(target);
                        status.setText("Created " + result.relativePath());
                    } catch (IOException e) {
                        error(e.getMessage());
                    }
                });
    }

    private void importPack() {
        JFileChooser chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.FILES_AND_DIRECTORIES);
        chooser.setDialogTitle("Pick a pack folder, a .zip or a mod .jar");
        if (chooser.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        try (me.m0dii.modules.datapack.PackImporter importer = me.m0dii.modules.datapack.PackImporter.open(chooser.getSelectedFile().toPath())) {
            var request = ImportDialog.ask(frame, "Import from " + chooser.getSelectedFile().getName(), importer,
                    workspace.packs(), resources.packs());
            if (request.isEmpty()) {
                return;
            }
            var r = request.get();
            var result = importer.copy(r.chosen(), r.dataPack(), workspace, r.resourcePack(), resources, r.from(), r.to(), r.overwrite());
            refreshTrees();
            status.setText("Imported " + result.copied() + " file(s), skipped " + result.skipped()
                    + (result.problems().isEmpty() ? "." : ", " + result.problems().size() + " problem(s)."));
            if (!result.problems().isEmpty()) {
                print(result.problems());
                bottom.setSelectedIndex(1);
            }
        } catch (IOException | RuntimeException e) {
            error("Could not import: " + e.getMessage());
        }
    }

    /** Copies a binary game data file (a structure) into a data pack the user picks, then opens it. */
    private void copyData(String folder, String id, byte[] data, String extension) {
        List<Path> packs;
        try {
            packs = workspace.packs();
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        if (packs.isEmpty()) {
            error("Create a pack first (New Pack).");
            return;
        }
        Path selected = activeTree().selected();
        CreateFromDialog.ask(frame, packs, packOf(selected), IdeWindow::namespaceOf, folder, id, extension, "data")
                .ifPresent(result -> {
                    try {
                        Path target = workspace.resolve(result.pack().resolve(result.relativePath()));
                        if (Files.exists(target)) {
                            error(result.relativePath() + " already exists.");
                            return;
                        }
                        workspace.writeBytes(target, data);
                        refreshTrees();
                        openFile(target);
                        reveal(target);
                        status.setText("Created " + result.relativePath() + ". Reload (F5) to load it.");
                    } catch (IOException e) {
                        error(e.getMessage());
                    }
                });
    }

    /** Makes an empty PNG in a resource pack folder and opens it in the image editor. */
    private void newTexture(Path folder) {
        JTextField name = new JTextField("example", 18);
        JComboBox<Integer> size = new JComboBox<>(new Integer[]{16, 32, 64, 128});
        Object[] form = {"Name (a-z, 0-9, _, may include folders)", name, "Size in pixels", size};
        if (JOptionPane.showConfirmDialog(frame, form, "New Texture", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) {
            return;
        }
        String file = name.getText().strip();
        if (!file.matches("[a-z0-9_.-]+(/[a-z0-9_.-]+)*")) {
            error("Names may only use a-z, 0-9, _ . - (and / for folders).");
            return;
        }
        try {
            Path target = resources.resolve(folder.resolve(file + ".png"));
            if (Files.exists(target)) {
                error(file + ".png already exists.");
                return;
            }
            int px = (Integer) size.getSelectedItem();
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(px, px, java.awt.image.BufferedImage.TYPE_INT_ARGB), "png", out);
            resources.writeBytes(target, out.toByteArray());
            refreshTrees();
            openFile(target);
            reveal(target);
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    /** Opens the function with this id from one of the packs, if one of them has it. */
    private void openFunction(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) {
            return;
        }
        try {
            for (Path pack : workspace.packs()) {
                Path file = pack.resolve("data").resolve(id.substring(0, colon)).resolve("function")
                        .resolve(id.substring(colon + 1) + ".mcfunction");
                if (Files.isRegularFile(file)) {
                    openFile(file);
                    return;
                }
            }
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        status.setText(id + " is not in your packs.");
    }

    /** Paints coverage on every open function, or clears it when {@code profile} is null. */
    private void applyCoverage(DatapackGame.Profile profile) {
        String message = null;
        for (EditorTab tab : tabs()) {
            String id = functionId(tab.file());
            String result = id == null ? null
                    : tab.showCoverage(profile == null ? null : ProfilePanel.find(profile, id));
            if (profile != null && tab == current() && id != null) {
                message = ProfilePanel.find(profile, id) == null ? id + " did not run while recording." : result;
            }
        }
        if (message != null) {
            status.setText(message);
        }
    }

    private String functionId(Path file) {
        Path pack = packOf(file);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, file);
        return id != null && file.toString().endsWith(".mcfunction") ? id : null;
    }

    private void editorSelectionChanged() {
        refreshPackPill();
        refreshProblems();
        if (profilePanel != null && profilePanel.coverageOn()) {
            applyCoverage(profilePanel.profile());
        }
    }

    EditorTab current() {
        return editors.getSelectedComponent() instanceof EditorTab tab ? tab : null;
    }

    private List<EditorTab> tabs() {
        List<EditorTab> tabs = new ArrayList<>();
        for (Component component : editors.components()) {
            if (component instanceof EditorTab tab) {
                tabs.add(tab);
            }
        }
        return tabs;
    }

    private List<FileTab> fileTabs() {
        List<FileTab> tabs = new ArrayList<>();
        for (Component component : editors.components()) {
            if (component instanceof FileTab tab) {
                tabs.add(tab);
            }
        }
        return tabs;
    }

    private PackWorkspace ws(Path file) {
        return file != null && file.toAbsolutePath().normalize().startsWith(resources.root()) ? resources : workspace;
    }

    private ProjectTree treeFor(Path file) {
        return ws(file) == resources ? resourceTree : tree;
    }

    /** Small expand/collapse buttons that sit at the right end of the tree tabs and act on the visible tree. */
    private JComponent treeButtons() {
        JToolBar bar = new JToolBar();
        bar.setFloatable(false);
        bar.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 2));
        JButton expand = new JButton("⊞");
        expand.setToolTipText("Expand all folders");
        expand.addActionListener(e -> activeTree().expandAll());
        JButton collapse = new JButton("⊟");
        collapse.setToolTipText("Collapse all folders");
        collapse.addActionListener(e -> activeTree().collapseAll());
        for (JButton b : new JButton[]{expand, collapse}) {
            b.setFocusable(false);
            b.putClientProperty("JButton.buttonType", "toolBarButton");
            bar.add(b);
        }
        return bar;
    }

    private SearchPanel.Host searchHost() {
        return new SearchPanel.Host() {
            @Override
            public List<Path> packs() {
                List<Path> all = new ArrayList<>();
                try {
                    all.addAll(workspace.packs());
                    all.addAll(resources.packs());
                } catch (IOException e) {
                    // Whatever was listed is searched.
                }
                return all;
            }

            @Override
            public void open(Path file, int line, int column, int length) {
                openFile(file);
                SwingUtilities.invokeLater(() -> {
                    EditorTab tab = current();
                    if (tab != null && tab.file().equals(file)) {
                        tab.goToMatch(line, column, length);
                    }
                });
            }

            @Override
            public void saveAll() {
                IdeWindow.this.saveAll();
            }

            @Override
            public void write(Path file, String text) throws IOException {
                ws(file).write(file, text);
            }

            @Override
            public void changed() {
                checkExternalChanges();
                refreshTrees();
            }

            @Override
            public String display(Path file) {
                for (Path pack : packs()) {
                    if (file.startsWith(pack)) {
                        return pack.getFileName() + "/" + pack.relativize(file).toString().replace('\\', '/');
                    }
                }
                return file.toString();
            }
        };
    }

    /** Shows the Search tab, with the selected word (when there is one line of it) ready to look for. */
    private void showSearch() {
        EditorTab tab = current();
        String selected = tab == null ? null : tab.text.getSelectedText();
        showSide("Search");
        searchPanel.focusQuery(selected);
    }

    private ProjectTree activeTree() {
        return trees.getSelectedIndex() == 1 ? resourceTree : tree;
    }

    private PackWorkspace activeWorkspace() {
        return trees.getSelectedIndex() == 1 ? resources : workspace;
    }

    private void refreshTrees() {
        tree.refresh();
        resourceTree.refresh();
    }

    private void reveal(Path file) {
        treeFor(file).reveal(file);
    }

    public void openFile(Path file) {
        for (EditorTab tab : tabs()) {
            if (tab.file().equals(file)) {
                editors.setSelectedComponent(tab);
                return;
            }
        }
        for (FileTab tab : fileTabs()) {
            if (tab.file().equals(file)) {
                editors.setSelectedComponent(tab.component());
                return;
            }
        }
        try {
            FileTab special = specialTab(file);
            if (special != null) {
                editors.addTab(special.title(), FileIcons.of(file), special.component());
                editors.setSelectedComponent(special.component());
                ((CardLayout) center.getLayout()).show(center, "editors");
                return;
            }
            EditorTab tab = new EditorTab(game, assets, file, ws(file).read(file), this::tabChanged);
            tab.saveEverything = this::saveAll;
            tab.graphAction = this::showDialogGraph;
            tab.createDialogFont = this::createDialogFont;
            tab.editFontAction = this::openFontFile;
            tab.dialogIds = () -> new ArrayList<>(listDialogs().keySet());
            tab.glyphToDialogAction = this::glyphToDialog;
            tab.tagAction = (tagName, dialogId) -> addToTag(tab.file(), tagName, dialogId);
            tab.modified = EditorTab.modifiedTime(file);
            editors.addTab(tab.title(), FileIcons.of(tab.file()), tab);
            editors.setSelectedComponent(tab);
            ((CardLayout) center.getLayout()).show(center, "editors");
            tab.text.requestFocusInWindow();
        } catch (IOException e) {
            error("Could not open " + file.getFileName() + ": " + e.getMessage());
        } catch (RuntimeException e) {
            // A form that cannot be built must not leave a half-made tab: say so, and open the plain text instead if possible.
            error("Could not open " + file.getFileName() + ": " + e);
        }
    }

    /** A tab for files that are not text, or null when the file should open as text. */
    private FileTab specialTab(Path file) throws IOException {
        String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
        if (name.endsWith(".png")) {
            return new ImageTab(ws(file), file, this::fileTabChanged);
        }
        if (name.endsWith(".nbt")) {
            return new NbtTab(game, ws(file), file, this::fileTabChanged);
        }
        return null;
    }

    private void fileTabChanged(FileTab tab) {
        if (tab instanceof ImageTab image) {
            Path pack = packOf(image.file());
            String id = pack == null ? null : PackWorkspace.resourceId(pack, image.file());
            if (id != null) {
                if (image.dirty()) {
                    java.awt.image.BufferedImage copy = image.current();
                    java.awt.image.BufferedImage snapshot = new java.awt.image.BufferedImage(copy.getWidth(), copy.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
                    snapshot.getGraphics().drawImage(copy, 0, 0, null);
                    liveTextures.put(id, snapshot);
                } else {
                    liveTextures.remove(id);
                }
            }
            refreshPreviewsSoon();
        }
        editors.setTitle(tab.component(), tab.title());
    }

    private long lastPull;

    /** On a server: looks for changes other people made, at most every few seconds. */
    private void pullSoon() {
        if (!game.remote() || System.currentTimeMillis() - lastPull < 5000) {
            return;
        }
        lastPull = System.currentTimeMillis();
        game.pull().whenComplete((text, failure) -> SwingUtilities.invokeLater(() -> {
            if (failure != null) {
                status.setText("Could not check the server: " + cause(failure));
            } else {
                refreshTrees();
                checkExternalChanges();
                if (!text.startsWith("0 downloaded, 0 uploaded, 0 removed")) {
                    status.setText("Updated from the server: " + text);
                }
            }
        }));
    }

    /** The Refresh command: on a server it also fetches what changed there. */
    private void syncAndRefresh() {
        lastPull = 0;
        refreshTrees();
        pullSoon();
    }

    private Timer previewTimer;

    /** Redraws model previews shortly after a texture changed, so they never show the old picture. */
    private void refreshPreviewsSoon() {
        if (previewTimer == null) {
            previewTimer = new Timer(250, e -> tabs().forEach(EditorTab::refreshFormIfModel));
            previewTimer.setRepeats(false);
        }
        previewTimer.restart();
    }

    private void tabChanged(EditorTab tab) {
        editors.setTitle(tab, tab.title());
        refreshProblems();
    }

    private boolean save(EditorTab tab) {
        if (tab == null) {
            return false;
        }
        try {
            ws(tab.file()).write(tab.file(), tab.text.getText());
            tab.markSaved(EditorTab.modifiedTime(tab.file()));
            status.setText("Saved " + tab.file().getFileName());
            return true;
        } catch (IOException e) {
            error("Could not save " + tab.file().getFileName() + ": " + e.getMessage());
            return false;
        }
    }

    /** Saves whichever tab is showing, text or not. */
    private boolean saveCurrent() {
        if (editors.getSelectedComponent() instanceof FileTab tab) {
            try {
                tab.save();
                status.setText("Saved " + tab.file().getFileName());
                return true;
            } catch (IOException e) {
                error("Could not save " + tab.file().getFileName() + ": " + e.getMessage());
                return false;
            }
        }
        return save(current());
    }

    private boolean saveAll() {
        boolean ok = true;
        for (FileTab tab : fileTabs()) {
            if (tab.dirty()) {
                try {
                    tab.save();
                } catch (IOException e) {
                    error("Could not save " + tab.file().getFileName() + ": " + e.getMessage());
                    ok = false;
                }
            }
        }
        for (EditorTab tab : tabs()) {
            if (tab.dirty()) {
                ok &= save(tab);
            }
        }
        return ok;
    }

    private boolean confirm(String message) {
        return JOptionPane.showConfirmDialog(frame, message, "Datapack Editor", JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.WARNING_MESSAGE) == JOptionPane.OK_OPTION;
    }

    private void closeTab(Component component) {
        if (component instanceof FileTab file) {
            if (file.dirty() && !confirm(file.file().getFileName() + " has unsaved changes. Discard them?")) {
                return;
            }
            editors.removeTab(component);
            if (editors.getTabCount() == 0) {
                ((CardLayout) center.getLayout()).show(center, "welcome");
            }
            return;
        }
        EditorTab tab = (EditorTab) component;
        if (tab.dirty() && !confirm(tab.file().getFileName() + " has unsaved changes. Discard them?")) {
            return;
        }
        stopBlinking(tab);
        editors.removeTab(tab);
        if (editors.getTabCount() == 0) {
            ((CardLayout) center.getLayout()).show(center, "welcome");
        }
        refreshProblems();
    }

    public boolean close() {
        long unsaved = tabs().stream().filter(EditorTab::dirty).count() + fileTabs().stream().filter(FileTab::dirty).count();
        if (unsaved > 0 && !confirm(unsaved + " file(s) have unsaved changes. Discard them?")) {
            return false;
        }
        watchTimer.stop();
        stopBlinking(frame);
        frame.dispose();
        if (open == this) {
            open = null;
        }
        return true;
    }

    /** Picks up edits made by another program, without touching files that have unsaved changes here. */
    private void checkExternalChanges() {
        refreshTrees();
        for (EditorTab tab : tabs()) {
            long now = EditorTab.modifiedTime(tab.file());
            if (now != 0 && now != tab.modified) {
                if (tab.dirty()) {
                    status.setText(tab.file().getFileName() + " changed on disk; saving will overwrite that change.");
                } else {
                    try {
                        tab.reloadFrom(ws(tab.file()).read(tab.file()));
                        tab.modified = now;
                        tabChanged(tab);
                    } catch (IOException e) {
                        status.setText("Could not reread " + tab.file().getFileName());
                    }
                }
            }
        }
    }

    // ---- creating ----

    private void newPack() {
        boolean resource = activeWorkspace() == resources;
        NewPackDialog.ask(frame, activeWorkspace().root(), resource ? game.resourcePackFormat() : game.packFormat(), resource)
                .ifPresent(r -> createPack(r.name(), r.namespace(), r.description(), resource));
    }

    public Path createPack(String name, String namespace, String description) {
        return createPack(name, namespace, description, false);
    }

    public Path createPack(String name, String namespace, String description, boolean resource) {
        try {
            int[] format = resource ? game.resourcePackFormat() : game.packFormat();
            Path pack = resource ? resources.createResourcePack(name, namespace, description, format[0], format[1])
                    : workspace.createPack(name, namespace, description, format[0], format[1]);
            refreshTrees();
            reveal(pack);
            status.setText("Created " + name + ". Reload (F5) to load it.");
            return pack;
        } catch (IOException e) {
            error(e.getMessage());
            return null;
        }
    }

    private void newContent() {
        List<Path> packs;
        try {
            packs = activeWorkspace().packs();
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        if (packs.isEmpty()) {
            newPack();
            return;
        }
        boolean resource = activeWorkspace() == resources;
        Path selected = activeTree().selected() != null ? activeTree().selected() : current() != null ? current().file() : null;
        NewContentDialog.ask(frame, game, packs, packOf(selected), IdeWindow::namespaceOf,
                        resource ? PackTemplates.resourceTemplates() : PackTemplates.all(), !resource)
                .ifPresent(r -> createContent(r.pack(), r.template(), r.namespace(), r.name()));
    }

    public void createContent(Path pack, PackTemplates.Template template, String namespace, String name) {
        if (!PackWorkspace.validNamespace(namespace) || !name.matches("[a-z0-9_.-]+(/[a-z0-9_.-]+)*")
                || name.contains("..")) {
            error("Namespace and name may only use a-z, 0-9, _ . - (and / in names).");
            return;
        }
        try {
            List<Path> changed = ws(pack).apply(pack, template.files(namespace, name));
            checkExternalChanges();
            if (changed.isEmpty()) {
                status.setText("Nothing created: those files already exist.");
                return;
            }
            openFile(changed.getFirst());
            reveal(changed.getFirst());
            status.setText("Created " + changed.size() + " file(s). Reload (F5) to load them.");
            if (ws(pack) == resources) {
                changed.stream().filter(f -> f.toString().replace('\\', '/').contains("/items/")).findFirst().ifPresent(this::tryInGame);
            }
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    private Path packOf(Path path) {
        PackWorkspace owner = ws(path);
        if (path == null || !path.startsWith(owner.root()) || path.equals(owner.root())) {
            return null;
        }
        return owner.root().resolve(owner.root().relativize(path).getName(0));
    }

    private static String namespaceOf(Path pack) {
        Path namespaces = Files.isDirectory(pack.resolve("data")) ? pack.resolve("data") : pack.resolve("assets");
        try (Stream<Path> children = Files.list(namespaces)) {
            return children.map(p -> p.getFileName().toString()).filter(n -> !n.equals("minecraft"))
                    .sorted().findFirst().orElse(pack.getFileName().toString().toLowerCase(java.util.Locale.ROOT));
        } catch (IOException e) {
            return "my_pack";
        }
    }

    private void treeMenu(JPopupMenu menu, Path path) {
        if (path == null) {
            menuItem(menu, "New Pack…", this::newPack);
            menuItem(menu, "Expand all folders", () -> activeTree().expandAll());
            menuItem(menu, "Collapse all folders", () -> activeTree().collapseAll());
            menuItem(menu, "Refresh", this::syncAndRefresh);
            return;
        }
        Path folder = Files.isDirectory(path) ? path : path.getParent();
        menuItem(menu, "New file…", () -> newFile(folder));
        if (ws(path) == resources) {
            menuItem(menu, "New texture…", () -> newTexture(folder));
        }
        menuItem(menu, "New from template…", this::newContent);
        if (ws(path) == resources && path.toString().replace('\\', '/').contains("/items/") && Files.isRegularFile(path)) {
            menuItem(menu, "Try in game…", Icons.Name.RUN, "", () -> tryInGame(path));
            String placeLabel = placementComplete(path) ? "Open placement function" : placementFile(path) != null ? "Complete placement function" : hasDatapack() ? "Add placement function" : "Create placement function";
            menuItem(menu, placeLabel, Icons.Name.RUN, "", () -> placementFunction(path));
        }
        Path pack = packOf(path);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, path);
        if (id != null && Files.isRegularFile(path)) {
            menuItem(menu, "Copy id " + id, () -> Toolkit.getDefaultToolkit().getSystemClipboard()
                    .setContents(new java.awt.datatransfer.StringSelection(id), null));
        }
        menu.addSeparator();
        menuItem(menu, "Duplicate", Icons.Name.COPY, "Ctrl+D", () -> duplicate(path));
        menuItem(menu, "Rename…", Icons.Name.RENAME, "F2", () -> rename(path));
        menuItem(menu, "Delete", Icons.Name.DELETE, "Del", () -> delete(path));
        menuItem(menu, "Expand all folders", () -> treeFor(path).expandAll());
        menuItem(menu, "Collapse all folders", () -> treeFor(path).collapseAll());
        menuItem(menu, "Refresh", this::syncAndRefresh);
    }

    private static void menuItem(JPopupMenu menu, String label, Icons.Name icon, String hint, Runnable action) {
        JMenuItem item = new JMenuItem("<html>" + label + "&nbsp;&nbsp;&nbsp;<font color='gray'>" + hint + "</font></html>");
        item.setIcon(Icons.of(icon));
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private static void menuItem(JPopupMenu menu, String label, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private void newFile(Path folder) {
        String name = JOptionPane.showInputDialog(frame, "File name (may include folders)", "example.mcfunction");
        if (name == null || name.isBlank()) {
            return;
        }
        try {
            Path file = ws(folder).resolve(folder.resolve(name.strip()));
            if (Files.exists(file)) {
                error(name + " already exists.");
                return;
            }
            ws(folder).write(file, name.endsWith(".json") ? "{}\n" : "");
            refreshTrees();
            openFile(file);
            reveal(file);
        } catch (IOException | java.nio.file.InvalidPathException e) {
            error(e.getMessage());
        }
    }

    // ---- file operations, all of them undoable ----

    private interface FileStep {
        void run() throws IOException;
    }

    private record FileOp(String label, FileStep undo, FileStep redo) {
    }

    private final java.util.Deque<FileOp> fileUndo = new java.util.ArrayDeque<>();
    private final java.util.Deque<FileOp> fileRedo = new java.util.ArrayDeque<>();

    private void remember(String label, FileStep undo, FileStep redo) {
        fileUndo.push(new FileOp(label, undo, redo));
        while (fileUndo.size() > 50) {
            fileUndo.removeLast();
        }
        fileRedo.clear();
    }

    private void undoFile() {
        FileOp op = fileUndo.poll();
        if (op == null) {
            status.setText("Nothing to undo in the file tree.");
            return;
        }
        try {
            op.undo().run();
            fileRedo.push(op);
            status.setText("Undid: " + op.label());
        } catch (IOException e) {
            error(e.getMessage());
        }
        refreshTrees();
    }

    private void redoFile() {
        FileOp op = fileRedo.poll();
        if (op == null) {
            status.setText("Nothing to redo in the file tree.");
            return;
        }
        try {
            op.redo().run();
            fileUndo.push(op);
            status.setText("Redid: " + op.label());
        } catch (IOException e) {
            error(e.getMessage());
        }
        refreshTrees();
    }

    /** Points open tabs at a file's new place; tabs that are not text are closed, as they cannot follow. */
    private void retarget(Path from, Path to) {
        for (EditorTab tab : tabs()) {
            if (tab.file().startsWith(from)) {
                tab.moved(tab.file().equals(from) ? to : to.resolve(from.relativize(tab.file())));
            }
        }
        for (FileTab tab : fileTabs()) {
            if (tab.file().startsWith(from) && !tab.dirty()) {
                editors.removeTab(tab.component());
            }
        }
        if (editors.getTabCount() == 0) {
            ((CardLayout) center.getLayout()).show(center, "welcome");
        }
    }

    private void rename(Path path) {
        String name = JOptionPane.showInputDialog(frame, "New name", path.getFileName().toString());
        if (name == null || name.equals(path.getFileName().toString())) {
            return;
        }
        String old = path.getFileName().toString();
        try {
            Path moved = ws(path).rename(path, name);
            retarget(path, moved);
            remember("rename " + old + " to " + name, () -> {
                Path back = ws(moved).rename(moved, old);
                retarget(moved, back);
            }, () -> {
                Path again = ws(path).rename(path, name);
                retarget(path, again);
            });
            refreshTrees();
            reveal(moved);
        } catch (IOException | java.nio.file.InvalidPathException e) {
            error(e.getMessage());
        }
    }

    private void delete(Path path) {
        boolean unsaved = tabs().stream().anyMatch(t -> t.file().startsWith(path) && t.dirty())
                || fileTabs().stream().anyMatch(t -> t.file().startsWith(path) && t.dirty());
        if (unsaved && !confirm(path.getFileName() + " has unsaved changes. Delete it anyway?")) {
            return;
        }
        try {
            Path[] kept = {ws(path).trash(path)};
            closeTabsUnder(path);
            remember("delete " + path.getFileName(), () -> ws(path).restore(kept[0], path), () -> {
                closeTabsUnder(path);
                kept[0] = ws(path).trash(path);
            });
            status.setText("Deleted " + path.getFileName() + ". Ctrl+Z brings it back.");
            refreshTrees();
            refreshProblems();
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    private void closeTabsUnder(Path path) {
        for (EditorTab tab : tabs()) {
            if (tab.file().startsWith(path)) {
                stopBlinking(tab);
                editors.removeTab(tab);
            }
        }
        for (FileTab tab : fileTabs()) {
            if (tab.file().startsWith(path)) {
                editors.removeTab(tab.component());
            }
        }
        if (editors.getTabCount() == 0) {
            ((CardLayout) center.getLayout()).show(center, "welcome");
        }
    }

    /** Remembers files that were just created so Ctrl+Z can take them away again and Ctrl+Y bring them back. */
    private void rememberCreated(String label, List<Path> created) {
        Path[] kept = new Path[created.size()];
        remember(label, () -> {
            for (int i = 0; i < created.size(); i++) {
                closeTabsUnder(created.get(i));
                kept[i] = ws(created.get(i)).trash(created.get(i));
            }
        }, () -> {
            for (int i = 0; i < created.size(); i++) {
                ws(created.get(i)).restore(kept[i], created.get(i));
            }
        });
    }

    private void duplicate(Path path) {
        try {
            Path copy = ws(path).copy(path, path.getParent());
            rememberCreated("duplicate " + path.getFileName(), List.of(copy));
            refreshTrees();
            reveal(copy);
            status.setText("Created " + copy.getFileName());
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    private void moveFile(Path path, Path folder) {
        if (path.getParent().equals(folder)) {
            return;
        }
        try {
            if (ws(path) != ws(folder)) {
                error("Files cannot move between datapacks and resource packs.");
                return;
            }
            Path moved = ws(path).move(path, folder);
            retarget(path, moved);
            Path original = path.getParent();
            remember("move " + path.getFileName(), () -> {
                Path back = ws(moved).move(moved, original);
                retarget(moved, back);
            }, () -> {
                Path again = ws(path).move(path, folder);
                retarget(path, again);
            });
            refreshTrees();
            reveal(moved);
            status.setText("Moved " + path.getFileName() + " to " + folder.getFileName());
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    private void copyInto(Path path, Path folder) {
        try {
            if (ws(path) != ws(folder)) {
                error("Files cannot be copied between datapacks and resource packs here. Use Import instead.");
                return;
            }
            Path copy = ws(path).copy(path, folder);
            rememberCreated("copy " + path.getFileName(), List.of(copy));
            refreshTrees();
            reveal(copy);
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    private void importFiles(List<Path> outside, Path folder) {
        List<Path> created = new ArrayList<>();
        try {
            for (Path file : outside) {
                created.add(ws(folder).importFrom(file, folder));
            }
        } catch (IOException e) {
            error(e.getMessage());
        }
        if (!created.isEmpty()) {
            rememberCreated("import " + created.size() + " file(s)", created);
            refreshTrees();
            reveal(created.getFirst());
            status.setText("Imported " + created.size() + " file(s) into " + folder.getFileName());
        }
    }

    private ProjectTree.Actions treeActions() {
        return new ProjectTree.Actions() {
            @Override
            public void delete(Path path) {
                IdeWindow.this.delete(path);
            }

            @Override
            public void rename(Path path) {
                IdeWindow.this.rename(path);
            }

            @Override
            public void duplicate(Path path) {
                IdeWindow.this.duplicate(path);
            }

            @Override
            public void newFile(Path folder) {
                IdeWindow.this.newFile(folder);
            }

            @Override
            public void copyId(Path path) {
                String id = idOf(path);
                if (id != null) {
                    Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(id), null);
                    status.setText("Copied " + id);
                }
            }

            @Override
            public void refresh() {
                syncAndRefresh();
            }

            @Override
            public void move(Path path, Path folder) {
                moveFile(path, folder);
            }

            @Override
            public void copyInto(Path path, Path folder) {
                IdeWindow.this.copyInto(path, folder);
            }

            @Override
            public void importFiles(List<Path> outside, Path folder) {
                IdeWindow.this.importFiles(outside, folder);
            }

            @Override
            public String idOf(Path path) {
                Path pack = packOf(path);
                return pack == null || !Files.isRegularFile(path) ? null : PackWorkspace.resourceId(pack, path);
            }
        };
    }

    /** For the self test: presses Delete on a file in the tree, undoes it, moves it and undoes that; null when all is well. */
    public String checkTreeKeys(Path file, Path otherFolder) {
        refreshTrees();
        reveal(file);
        ProjectTree active = treeFor(file);
        if (!file.equals(active.selected())) {
            return "The file is not selected in the tree: " + active.selected();
        }
        Action delete = active.getActionMap().get("m0.delete");
        if (delete == null) {
            return "The tree has no Delete key binding.";
        }
        delete.actionPerformed(new ActionEvent(active, 0, "delete"));
        if (Files.exists(file)) {
            return "Delete did nothing.";
        }
        undoFile();
        if (!Files.exists(file)) {
            return "Undo did not bring the file back.";
        }
        moveFile(file, otherFolder);
        Path moved = otherFolder.resolve(file.getFileName());
        if (!Files.exists(moved) || Files.exists(file)) {
            return "Drag and drop move did not move the file.";
        }
        undoFile();
        if (!Files.exists(file) || Files.exists(moved)) {
            return "Undo did not move the file back.";
        }
        redoFile();
        if (!Files.exists(moved)) {
            return "Redo did not move the file again.";
        }
        undoFile();
        return null;
    }

    /** Opens the commands to give or place an item defined by an {@code assets/<ns>/items/<name>.json} file. */
    private boolean hasDatapack() {
        try {
            return !workspace.packs().isEmpty();
        } catch (IOException e) {
            return false;
        }
    }

    /** The place function of an item definition when a datapack already has one, else null. */
    private Path placementFile(Path itemFile) {
        Path pack = packOf(itemFile);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, itemFile);
        if (id == null) {
            return null;
        }
        String ns = id.substring(0, id.indexOf(':'));
        String name = id.substring(id.indexOf(':') + 1);
        try {
            for (Path datapack : workspace.packs()) {
                Path file = datapack.resolve("data").resolve(ns).resolve(me.m0dii.modules.datapack.PlacementFunctions.relativePath(name, ""));
                if (Files.isRegularFile(file)) {
                    return file;
                }
            }
        } catch (IOException e) {
            // None found.
        }
        return null;
    }

    /** True when a datapack has every placement file for the item and none is out of date. */
    private boolean placementComplete(Path itemFile) {
        Path pack = packOf(itemFile);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, itemFile);
        if (id == null) {
            return false;
        }
        String ns = id.substring(0, id.indexOf(':'));
        String name = id.substring(id.indexOf(':') + 1);
        try {
            for (Path datapack : workspace.packs()) {
                boolean all = true;
                for (String rel : me.m0dii.modules.datapack.PlacementFunctions.allPaths(name)) {
                    Path file = datapack.resolve("data").resolve(ns).resolve(rel);
                    if (!Files.isRegularFile(file) || (rel.endsWith(".json")
                            && me.m0dii.modules.datapack.PlacementFunctions.isOldAdvancement(Files.readString(file)))) {
                        all = false;
                        break;
                    }
                }
                if (all) {
                    return true;
                }
            }
        } catch (IOException e) {
            return false;
        }
        return false;
    }

    /** The function id to offer in Try in game: {@code ns:place/name} when it exists in a datapack. */
    private String placementOf(String itemId) {
        int colon = itemId.indexOf(':');
        String ns = itemId.substring(0, colon);
        String name = itemId.substring(colon + 1);
        try {
            for (Path datapack : workspace.packs()) {
                if (Files.isRegularFile(datapack.resolve("data").resolve(ns).resolve(me.m0dii.modules.datapack.PlacementFunctions.relativePath(name, "")))) {
                    return me.m0dii.modules.datapack.PlacementFunctions.functionId(ns, name);
                }
            }
        } catch (IOException e) {
            // No placement function.
        }
        return null;
    }

    /** Opens the item's placement function, or writes one (and the datapack for it, if there is none) first. */
    private void placementFunction(Path itemFile) {
        if (placementComplete(itemFile)) {
            openFile(placementFile(itemFile));
            return;
        }
        Path pack = packOf(itemFile);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, itemFile);
        if (id == null) {
            error("Pick an item definition (a file in assets/<namespace>/items/) first.");
            return;
        }
        String ns = id.substring(0, id.indexOf(':'));
        String name = id.substring(id.indexOf(':') + 1);
        String definition;
        try {
            definition = ws(itemFile).read(itemFile);
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        status.setText("Looking at the model…");
        Thread worker = new Thread(() -> {
            String model = me.m0dii.modules.datapack.PlacementFunctions.modelOf(definition);
            var shape = model == null ? null
                    : me.m0dii.modules.datapack.PlacementFunctions.shapeOf(me.m0dii.modules.datapack.ModelPreview.normal(model), assets::modelText);
            SwingUtilities.invokeLater(() -> {
                if (shape == null) {
                    error("The item definition does not point at a model, so there is no shape to place.");
                    return;
                }
                writePlacement(ns, name, shape);
            });
        }, "m0-placement");
        worker.setDaemon(true);
        worker.start();
    }

    private void writePlacement(String ns, String name, me.m0dii.modules.datapack.PlacementFunctions.Shape shape) {
        try {
            List<Path> packs = workspace.packs();
            Path target;
            if (packs.isEmpty()) {
                int[] format = game.packFormat();
                target = workspace.createPack(ns, ns, "Placement functions for " + ns, format[0], format[1]);
            } else if (packs.size() == 1) {
                target = packs.getFirst();
            } else {
                Object choice = JOptionPane.showInputDialog(frame, "Which datapack should get the placement functions?", "Placement function",
                        JOptionPane.PLAIN_MESSAGE, null, packs.stream().map(p -> p.getFileName().toString()).toArray(), packs.getFirst().getFileName().toString());
                if (choice == null) {
                    status.setText(" ");
                    return;
                }
                target = packs.stream().filter(p -> p.getFileName().toString().equals(choice)).findFirst().orElse(packs.getFirst());
            }
            Map<String, String> files = new java.util.LinkedHashMap<>();
            me.m0dii.modules.datapack.PlacementFunctions.files(ns, name, shape)
                    .forEach((path, text) -> files.put("data/" + ns + "/" + path, text));
            // An advancement from an earlier version is rejected by the game and would stop every reload: replace it.
            Path advancement = target.resolve("data").resolve(ns).resolve("advancement/place/" + name + ".json");
            if (Files.isRegularFile(advancement)
                    && me.m0dii.modules.datapack.PlacementFunctions.isOldAdvancement(Files.readString(advancement))) {
                Files.delete(advancement);
            }
            List<Path> changed = workspace.apply(target, files);
            refreshTrees();
            if (!changed.isEmpty()) {
                openFile(changed.getFirst());
                reveal(changed.getFirst());
            }
            status.setText("Added placement functions for " + ns + ":" + name + " (" + shape.why() + "). Reload (F5), then use Try in game.");
        } catch (IOException e) {
            error(e.getMessage());
        }
    }

    private void tryInGame(Path file) {
        Path pack = file == null ? null : packOf(file);
        String id = pack == null ? null : PackWorkspace.resourceId(pack, file);
        if (id == null || !file.toString().replace('\\', '/').contains("/items/")) {
            error("Pick an item definition (a file in assets/<namespace>/items/) first.");
            return;
        }
        // Looking the model up can ask the game, so it happens off the event thread.
        String folder = pack.getFileName().toString();
        String text;
        try {
            text = ws(file).read(file);
        } catch (IOException e) {
            text = "{}";
        }
        String source = text;
        Thread worker = new Thread(() -> {
            boolean flat = false;
            try {
                com.google.gson.JsonObject json = com.google.gson.JsonParser.parseString(source).getAsJsonObject();
                if (json.has("model") && json.get("model").isJsonObject() && json.getAsJsonObject("model").has("model")) {
                    String model = json.getAsJsonObject("model").get("model").getAsString();
                    flat = me.m0dii.modules.datapack.ModelPreview.load(me.m0dii.modules.datapack.ModelPreview.normal(model), assets::modelText).flat();
                }
            } catch (RuntimeException e) {
                // Unreadable: treat it as a block-like model.
            }
            boolean isFlat = flat;
            SwingUtilities.invokeLater(() -> new TryItDialog(frame, game, folder, id, isFlat, placementOf(id)).setVisible(true));
        }, "m0-try-it");
        worker.setDaemon(true);
        worker.start();
    }

    /** For the self test: splits the editor area with two files open, checks the panes, and folds them back. */
    public String checkSplit(Path first, Path second, java.util.function.Consumer<java.awt.image.BufferedImage> shot) {
        openFile(first);
        openFile(second);
        int tabs = editors.getTabCount();
        if (!editors.splitSelected(JSplitPane.HORIZONTAL_SPLIT)) {
            return "Could not split.";
        }
        if (editors.paneCount() != 2 || editors.getTabCount() != tabs) {
            return "Expected two panes with " + tabs + " tabs, got " + editors.paneCount() + " and " + editors.getTabCount();
        }
        frame.getContentPane().validate();
        shot.accept(snapshot());
        if (!editors.moveSelectedToNext() || editors.paneCount() != 1 || editors.getTabCount() != tabs) {
            return "Moving the tab back did not fold the empty pane.";
        }
        // Dragging a tab onto the bottom edge splits the pane in two, one above the other.
        if (!editors.dropSelectedOnEdge("BOTTOM") || editors.paneCount() != 2 || editors.getTabCount() != tabs) {
            return "Dropping a tab on an edge did not split the pane.";
        }
        if (!editors.moveSelectedToNext() || editors.paneCount() != 1) {
            return "The pane made by a drop did not fold away.";
        }
        return null;
    }

    /** Opens a font such as {@code my:icons} from the resource packs in the glyph editor. */
    private void openFontFile(String id) {
        int colon = id.indexOf(':');
        String namespace = id.substring(0, colon);
        String path = id.substring(colon + 1);
        try {
            for (Path pack : resources.packs()) {
                Path file = pack.resolve("assets").resolve(namespace).resolve("font").resolve(path + ".json");
                if (Files.isRegularFile(file)) {
                    openFile(file);
                    reveal(file);
                    return;
                }
            }
        } catch (IOException e) {
            error(e.getMessage());
            return;
        }
        error("The font " + id + " is not in your resource packs (it may be one of the game's).");
    }

    /** Every dialog in the datapacks being edited, by id such as {@code ns:menu}. */
    private Map<String, Path> listDialogs() {
        Map<String, Path> found = new java.util.TreeMap<>();
        try {
            for (Path pack : workspace.packs()) {
                Path data = pack.resolve("data");
                if (!Files.isDirectory(data)) {
                    continue;
                }
                try (Stream<Path> walk = Files.walk(data)) {
                    walk.filter(Files::isRegularFile).forEach(f -> {
                        String id = dialogIdOf(f);
                        if (id != null) {
                            found.put(id, f);
                        }
                    });
                }
            }
        } catch (IOException e) {
            // Whatever was found is offered.
        }
        return found;
    }

    /** Asks which dialog and which text (title or a button label) should get the glyph, and puts it in front of the words. */
    private void glyphToDialog(String font, int code) {
        Map<String, Path> dialogs = listDialogs();
        if (dialogs.isEmpty()) {
            error("There are no dialogs in your datapacks yet. Make one with New Content, then come back.");
            return;
        }
        Object picked = JOptionPane.showInputDialog(frame, "Which dialog should get the glyph?", "Put glyph in a dialog",
                JOptionPane.PLAIN_MESSAGE, null, dialogs.keySet().toArray(), dialogs.keySet().iterator().next());
        if (picked == null) {
            return;
        }
        Path file = dialogs.get((String) picked);
        try {
            // Save an open copy first so the change is made to what is on screen.
            saveAll();
            com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(ws(file).read(file)).getAsJsonObject();
            List<String> names = new ArrayList<>();
            List<com.google.gson.JsonObject> owners = new ArrayList<>();
            List<String> keys = new ArrayList<>();
            names.add("Title");
            owners.add(root);
            keys.add("title");
            collectLabels(root, names, owners, keys);
            Object where = names.size() == 1 ? names.getFirst() : JOptionPane.showInputDialog(frame, "Put it in which text?", "Put glyph in a dialog",
                    JOptionPane.PLAIN_MESSAGE, null, names.toArray(), names.getFirst());
            if (where == null) {
                return;
            }
            int at = names.indexOf(where);
            com.google.gson.JsonObject owner = owners.get(at);
            String key = keys.get(at);
            com.google.gson.JsonObject piece = new com.google.gson.JsonObject();
            piece.addProperty("text", new String(Character.toChars(code)));
            piece.addProperty("font", font);
            com.google.gson.JsonArray array = new com.google.gson.JsonArray();
            com.google.gson.JsonElement old = owner.get(key);
            if (old != null && old.isJsonArray() && !old.getAsJsonArray().isEmpty() && old.getAsJsonArray().get(0).isJsonPrimitive()
                    && old.getAsJsonArray().get(0).getAsString().isEmpty()) {
                // Already "[\"\", ...]": the glyph goes right after the empty first entry.
                array.add("");
                array.add(piece);
                array.add(" ");
                for (int i = 1; i < old.getAsJsonArray().size(); i++) {
                    array.add(old.getAsJsonArray().get(i));
                }
            } else {
                // The empty first entry keeps the glyph's font from spreading to the words; the space is outside the glyph font.
                array.add("");
                array.add(piece);
                if (old != null && !(old.isJsonPrimitive() && old.getAsString().isEmpty())) {
                    array.add(" ");
                    array.add(old);
                }
            }
            owner.add(key, array);
            String json = me.m0dii.modules.datapack.JsonTools.pretty(root);
            StringBuilder escaped = new StringBuilder();
            json.codePoints().forEach(c -> escaped.append(c >= 0xE000 && c <= 0xF8FF ? String.format("\\u%04X", c) : new String(Character.toChars(c))));
            ws(file).write(file, escaped.toString());
            checkExternalChanges();
            openFile(file);
            status.setText("Put the glyph in " + picked + " (" + where + "). Turn the resource pack on to see it in the game.");
        } catch (IOException | RuntimeException e) {
            error("Could not change the dialog: " + e.getMessage());
        }
    }

    /** Finds the {@code label} texts of buttons anywhere in a dialog. */
    private static void collectLabels(com.google.gson.JsonElement element, List<String> names, List<com.google.gson.JsonObject> owners, List<String> keys) {
        if (element.isJsonArray()) {
            element.getAsJsonArray().forEach(e -> collectLabels(e, names, owners, keys));
        } else if (element.isJsonObject()) {
            com.google.gson.JsonObject object = element.getAsJsonObject();
            if (object.has("label")) {
                String text = me.m0dii.modules.datapack.DialogText.plain(object.get("label")).replaceAll("[\\uE000-\\uF8FF]", "").strip();
                names.add("Button: " + (text.isEmpty() ? "(no text)" : text) + (names.contains("Button: " + text) ? " #" + names.size() : ""));
                owners.add(object);
                keys.add("label");
            }
            object.entrySet().forEach(e -> {
                if (!e.getKey().equals("title") && !e.getKey().equals("label")) {
                    collectLabels(e.getValue(), names, owners, keys);
                }
            });
        }
    }

    /** Makes a font for dialog art (icons, a banner, negative space) in a resource pack; returns its id, or null. */
    private String createDialogFont() {
        Path pack = resourceTree.selected() != null ? packOf(resourceTree.selected()) : null;
        try {
            if (pack == null) {
                List<Path> packs = resources.packs();
                pack = packs.isEmpty() ? null : packs.getFirst();
            }
            if (pack == null) {
                error("Make a resource pack first (New Pack on the Resource packs tab).");
                return null;
            }
            String namespace = namespaceOf(pack);
            var template = PackTemplates.resourceTemplates().stream().filter(t -> t.id().equals("icon_font")).findFirst().orElseThrow();
            resources.apply(pack, template.files(namespace, "dialog_ui"));
            refreshTrees();
            status.setText("Made the font " + namespace + ":dialog_ui in " + pack.getFileName() + ". Turn that resource pack on to see it in the game.");
            return namespace + ":dialog_ui";
        } catch (IOException e) {
            error(e.getMessage());
            return null;
        }
    }

    /** Rescans the datapacks for dialogs and redraws the map of which opens which. */
    private void refreshDialogGraph(String focus) {
        Thread worker = new Thread(() -> {
            Map<String, String> dialogs = new java.util.LinkedHashMap<>();
            Map<String, Path> files = new HashMap<>();
            Map<String, List<String>> entries = new HashMap<>();
            try {
                for (Path pack : workspace.packs()) {
                    Path data = pack.resolve("data");
                    if (!Files.isDirectory(data)) {
                        continue;
                    }
                    try (Stream<Path> walk = Files.walk(data)) {
                        for (Path file : walk.filter(f -> f.toString().endsWith(".json")).toList()) {
                            Path relative = data.relativize(file);
                            if (relative.getNameCount() > 2 && relative.getName(1).toString().equals("dialog")) {
                                String id = PackWorkspace.resourceId(pack, file);
                                if (id != null) {
                                    dialogs.put(id, workspace.read(file));
                                    files.put(id, file);
                                }
                            } else if (relative.getNameCount() == 4 && relative.getName(0).toString().equals("minecraft")
                                    && relative.getName(1).toString().equals("tags") && relative.getName(2).toString().equals("dialog")) {
                                String name = relative.getName(3).toString().replace(".json", "");
                                String key = name.equals("pause_screen_additions") ? me.m0dii.modules.datapack.DialogGraph.PAUSE
                                        : name.equals("quick_actions") ? me.m0dii.modules.datapack.DialogGraph.QUICK : null;
                                if (key != null) {
                                    var json = com.google.gson.JsonParser.parseString(workspace.read(file)).getAsJsonObject();
                                    if (json.has("values")) {
                                        json.getAsJsonArray("values").forEach(v -> {
                                            if (v.isJsonPrimitive()) {
                                                entries.computeIfAbsent(key, k -> new ArrayList<>()).add(v.getAsString());
                                            }
                                        });
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (IOException | RuntimeException e) {
                // Whatever was read is still drawn.
            }
            var graph = me.m0dii.modules.datapack.DialogGraph.build(dialogs, entries);
            SwingUtilities.invokeLater(() -> {
                dialogFiles.clear();
                dialogFiles.putAll(files);
                EditorTab open = current();
                String shown = focus != null ? focus : open == null ? null : dialogIdOf(open.file());
                dialogGraph.show(graph, shown);
            });
        }, "m0-dialog-graph");
        worker.setDaemon(true);
        worker.start();
    }

    private static String dialogIdOf(Path file) {
        String path = file.toString().replace('\\', '/');
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("data/([^/]+)/dialog/(.+)\\.json$").matcher(path);
        return m.find() ? m.group(1) + ":" + m.group(2) : null;
    }

    private void openDialog(String id) {
        Path file = dialogFiles.get(id);
        if (file != null) {
            openFile(file);
        }
    }

    /** Shows the dialog map with a dialog marked. */
    private void showDialogGraph(String focus) {
        bottom.setSelectedComponent(dialogGraph);
        refreshDialogGraph(focus);
    }

    /**
     * Adds a dialog to a vanilla dialog tag, such as the pause menu additions, in the pack the file belongs to, keeping
     * what the tag already lists. A tag name starting with "-" removes the dialog from that tag in every pack instead.
     */
    private void addToTag(Path file, String tagName, String dialogId) {
        try {
            if (tagName.startsWith("-")) {
                removeFromTag(tagName.substring(1), dialogId);
                return;
            }
            Path pack = packOf(file);
            if (pack == null) {
                return;
            }
            String rel = "data/minecraft/tags/dialog/" + tagName + ".json";
            com.google.gson.JsonArray values = tagValues(ws(file), pack.resolve(rel));
            boolean present = false;
            for (var v : values) {
                present |= v.isJsonPrimitive() && v.getAsString().equals(dialogId);
            }
            if (!present) {
                values.add(dialogId);
            }
            ws(file).apply(pack, Map.of(rel, tagText(values)));
            refreshTrees();
        } catch (IOException | RuntimeException e) {
            error(String.valueOf(e.getMessage()));
        }
    }

    /** Lists what the tag holds in every pack, preselects {@code dialogId}, and removes what the user ticks. */
    private void removeFromTag(String tagName, String dialogId) throws IOException {
        String rel = "data/minecraft/tags/dialog/" + tagName + ".json";
        java.util.Set<String> entries = new java.util.TreeSet<>();
        for (Path pack : workspace.packs()) {
            Path tagFile = pack.resolve(rel);
            if (java.nio.file.Files.isRegularFile(tagFile)) {
                tagValues(workspace, tagFile).forEach(v -> {
                    if (v.isJsonPrimitive()) {
                        entries.add(v.getAsString());
                    }
                });
            }
        }
        String where = tagName.equals("pause_screen_additions") ? "the pause menu" : "the quick actions";
        if (entries.isEmpty()) {
            JOptionPane.showMessageDialog(frame, "Nothing is on " + where + " in your data packs.", "Remove", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        JList<String> list = new JList<>(entries.toArray(String[]::new));
        list.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        if (entries.contains(dialogId)) {
            list.setSelectedValue(dialogId, true);
        }
        Object[] prompt = {"These dialogs are on " + where + ". Pick the ones to take off:", new JScrollPane(list)};
        if (JOptionPane.showConfirmDialog(frame, prompt, "Remove from " + where, JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION || list.getSelectedValuesList().isEmpty()) {
            return;
        }
        java.util.Set<String> drop = new java.util.HashSet<>(list.getSelectedValuesList());
        for (Path pack : workspace.packs()) {
            Path tagFile = pack.resolve(rel);
            if (!java.nio.file.Files.isRegularFile(tagFile)) {
                continue;
            }
            com.google.gson.JsonArray values = tagValues(workspace, tagFile);
            com.google.gson.JsonArray kept = new com.google.gson.JsonArray();
            for (var v : values) {
                if (!(v.isJsonPrimitive() && drop.contains(v.getAsString()))) {
                    kept.add(v);
                }
            }
            if (kept.size() != values.size()) {
                workspace.apply(pack, Map.of(rel, tagText(kept)));
            }
        }
        refreshTrees();
        status.setText("Removed " + String.join(", ", drop) + " from " + where + ". Dialogs load when a world opens, so leave and rejoin the world.");
    }

    private static com.google.gson.JsonArray tagValues(PackWorkspace workspace, Path tagFile) throws IOException {
        if (!java.nio.file.Files.isRegularFile(tagFile)) {
            return new com.google.gson.JsonArray();
        }
        var json = com.google.gson.JsonParser.parseString(workspace.read(tagFile)).getAsJsonObject();
        return json.has("values") && json.get("values").isJsonArray() ? json.getAsJsonArray("values") : new com.google.gson.JsonArray();
    }

    private static String tagText(com.google.gson.JsonArray values) {
        com.google.gson.JsonObject root = new com.google.gson.JsonObject();
        root.add("values", values);
        return new com.google.gson.GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(root) + "\n";
    }

    // ---- menus ----

    private JMenuBar menuBar() {
        JMenuBar bar = new JMenuBar();
        JMenu file = new JMenu("File");
        file.setMnemonic('F');
        add(file, "New Pack…", Icons.Name.NEW_PACK, null, this::newPack);
        add(file, "New Content…", Icons.Name.NEW_FILE, ctrl(KeyEvent.VK_N), this::newContent);
        add(file, "New File…", null, ctrl(KeyEvent.VK_N, InputEvent.SHIFT_DOWN_MASK), () -> newFile(selectedFolder()));
        file.addSeparator();
        add(file, "Save", Icons.Name.SAVE, ctrl(KeyEvent.VK_S), this::saveCurrent);
        add(file, "Save All", null, ctrl(KeyEvent.VK_S, InputEvent.SHIFT_DOWN_MASK), () -> {
            if (saveAll()) {
                status.setText("Saved everything.");
            }
        });
        add(file, "Reload (data or resource pack)", Icons.Name.RELOAD, KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0), this::reload);
        file.addSeparator();
        add(file, "Import…", Icons.Name.IMPORT, null, this::importPack);
        file.addSeparator();
        add(file, "Close Tab", null, ctrl(KeyEvent.VK_W), () -> {
            if (editors.getSelectedComponent() != null) {
                closeTab(editors.getSelectedComponent());
            }
        });
        add(file, "Close Window", null, null, this::close);

        JMenu edit = new JMenu("Edit");
        edit.setMnemonic('E');
        add(edit, "Undo", Icons.Name.UNDO, ctrl(KeyEvent.VK_Z), this::undoAnything);
        add(edit, "Redo", Icons.Name.REDO, ctrl(KeyEvent.VK_Y), this::redoAnything);

        JMenu tools = new JMenu("Tools");
        tools.setMnemonic('T');
        add(tools, "Run Line as You", Icons.Name.RUN, ctrl(KeyEvent.VK_ENTER), this::runLine);
        add(tools, "Insert Crosshair Target", Icons.Name.TARGET, ctrl(KeyEvent.VK_I), this::insertCrosshair);
        add(tools, "Find in Files…", Icons.Name.SEARCH, ctrl(KeyEvent.VK_F, InputEvent.SHIFT_DOWN_MASK), this::showSearch);
        add(tools, "Roll Loot Table…", Icons.Name.RUN, null, this::rollLoot);
        add(tools, "Format JSON", Icons.Name.RENAME, ctrl(KeyEvent.VK_L, InputEvent.ALT_DOWN_MASK), this::formatJson);
        add(tools, "Snippets…", Icons.Name.SNIPPET, null, this::showSnippets);
        add(tools, "Try Item in Game…", Icons.Name.RUN, null, () -> {
            Path selected = resourceTree.selected();
            tryInGame(selected != null && trees.getSelectedIndex() == 1 ? selected : current() != null ? current().file() : null);
        });
        tools.addSeparator();
        add(tools, "Draw Selector In-game", Icons.Name.DRAW, ctrl(KeyEvent.VK_E), this::xrayFromEditor);
        add(tools, "Check Assets", Icons.Name.CHECK, null, this::checkAssets);

        JMenu view = new JMenu("View");
        view.setMnemonic('V');
        add(view, "Datapacks", null, alt(KeyEvent.VK_1), () -> {
            trees.setSelectedIndex(0);
            tree.requestFocusInWindow();
        });
        add(view, "Resource Packs", null, alt(KeyEvent.VK_2), () -> {
            trees.setSelectedIndex(1);
            resourceTree.requestFocusInWindow();
        });
        view.addSeparator();
        add(view, "Expand All Folders", null, null, () -> activeTree().expandAll());
        add(view, "Collapse All Folders", null, null, () -> activeTree().collapseAll());
        view.addSeparator();
        add(view, "Split Right", null, ctrl(KeyEvent.VK_BACK_SLASH), () -> {
            if (!editors.splitSelected(JSplitPane.HORIZONTAL_SPLIT)) {
                status.setText("Open at least two files in a pane to split it.");
            }
        });
        add(view, "Split Down", null, ctrl(KeyEvent.VK_BACK_SLASH, InputEvent.SHIFT_DOWN_MASK), () -> {
            if (!editors.splitSelected(JSplitPane.VERTICAL_SPLIT)) {
                status.setText("Open at least two files in a pane to split it.");
            }
        });
        add(view, "Move Tab to Next Pane", null, ctrl(KeyEvent.VK_BACK_SLASH, InputEvent.ALT_DOWN_MASK), () -> {
            if (!editors.moveSelectedToNext()) {
                status.setText("There is only one pane. Split first.");
            }
        });
        view.addSeparator();
        add(view, "Next Tab", null, ctrl(KeyEvent.VK_PAGE_DOWN), () -> cycleTab(1));
        add(view, "Previous Tab", null, ctrl(KeyEvent.VK_PAGE_UP), () -> cycleTab(-1));

        JMenu help = new JMenu("Help");
        help.setMnemonic('H');
        add(help, "Keyboard Shortcuts", null, KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0), this::showShortcuts);
        bar.add(file);
        bar.add(edit);
        bar.add(tools);
        bar.add(view);
        bar.add(help);
        return bar;
    }

    private static void add(JMenu menu, String label, Icons.Name icon, KeyStroke stroke, Runnable action) {
        JMenuItem item = new JMenuItem(label);
        if (icon != null) {
            item.setIcon(Icons.of(icon));
        }
        if (stroke != null) {
            item.setAccelerator(stroke);
        }
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private static KeyStroke ctrl(int key, int extra) {
        int mask = System.getProperty("os.name", "").startsWith("Mac") ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;
        return KeyStroke.getKeyStroke(key, mask | extra);
    }

    private static KeyStroke alt(int key) {
        return KeyStroke.getKeyStroke(key, InputEvent.ALT_DOWN_MASK);
    }

    private Path selectedFolder() {
        ProjectTree active = trees.getSelectedIndex() == 1 ? resourceTree : tree;
        Path selected = active.selected();
        if (selected == null) {
            try {
                List<Path> packs = ws(active == tree ? workspace.root() : resources.root()).packs();
                return packs.isEmpty() ? active == tree ? workspace.root() : resources.root() : packs.getFirst();
            } catch (IOException e) {
                return workspace.root();
            }
        }
        return Files.isDirectory(selected) ? selected : selected.getParent();
    }

    private void cycleTab(int by) {
        editors.cycle(by);
    }

    /** Undo for whatever has the focus: the file tree's file operations, or the open editor tab. */
    private void undoAnything() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus != null && SwingUtilities.isDescendingFrom(focus, trees)) {
            undoFile();
        } else if (editors.getSelectedComponent() instanceof Undoable tab) {
            tab.undoEdit();
        } else {
            undoFile();
        }
    }

    private void redoAnything() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus != null && SwingUtilities.isDescendingFrom(focus, trees)) {
            redoFile();
        } else if (editors.getSelectedComponent() instanceof Undoable tab) {
            tab.redoEdit();
        } else {
            redoFile();
        }
    }

    private void showShortcuts() {
        String[][] rows = {
                {"Files", ""}, {"Ctrl+N", "New content from a template"}, {"Ctrl+Shift+N", "New empty file in the selected folder"},
                {"Ctrl+S / Ctrl+Shift+S", "Save / save all"}, {"F5", "Save everything and reload data packs"},
                {"Ctrl+W", "Close the tab"}, {"Ctrl+PageUp / PageDown", "Previous / next tab"},
                {"File tree", ""}, {"Delete", "Delete (Ctrl+Z brings it back)"}, {"F2", "Rename"}, {"Ctrl+D", "Duplicate"},
                {"Enter", "Open file, or fold a folder"}, {"Ctrl+C / Ctrl+V", "Copy and paste files"},
                {"Ctrl+Shift+C", "Copy the file's id"}, {"Drag", "Move into a folder; Ctrl+drag copies; drop files from the desktop to import"},
                {"Drag onto an editor", "Inserts the file's id (textures and models too)"},
                {"Editing", ""}, {"Ctrl+Z / Ctrl+Y", "Undo / redo in the editor, NBT tree, image or file tree"},
                {"Ctrl+F", "Find in the file"}, {"Ctrl+Space", "Complete"}, {"Ctrl+mouse wheel", "Zoom the editor"},
                {"Game", ""}, {"Ctrl+Enter", "Run the line as you"}, {"Ctrl+I", "Insert what your crosshair points at"},
                {"Ctrl+E", "Draw the selector on this line in the world"}, {"Alt+1 / Alt+2", "Datapacks / resource packs tree"}};
        StringBuilder html = new StringBuilder("<html><table cellpadding=2>");
        for (String[] row : rows) {
            if (row[1].isEmpty()) {
                html.append("<tr><td colspan=2><br><b>").append(row[0]).append("</b></td></tr>");
            } else {
                html.append("<tr><td><code>").append(row[0]).append("</code></td><td>").append(row[1]).append("</td></tr>");
            }
        }
        JOptionPane.showMessageDialog(frame, new JScrollPane(new JLabel(html.append("</table></html>").toString())) {
            @Override
            public Dimension getPreferredSize() {
                return new Dimension(620, 520);
            }
        }, "Keyboard shortcuts", JOptionPane.PLAIN_MESSAGE);
    }

    // ---- game actions ----

    /** True when what you are working on is a resource pack: the focused tree tab, or else the open file. */
    private boolean inResourcePack() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (focus != null && SwingUtilities.isDescendingFrom(focus, trees)) {
            return trees.getSelectedIndex() == 1;
        }
        Component selected = editors.getSelectedComponent();
        if (selected instanceof EditorTab tab) {
            return ws(tab.file()) == resources;
        }
        if (selected instanceof FileTab tab) {
            return ws(tab.file()) == resources;
        }
        return trees.getSelectedIndex() == 1;
    }

    /** Saves everything, then turns on (if needed) and reloads the resource pack being worked on. */
    private void reloadResources() {
        if (reloading || !saveAll()) {
            return;
        }
        Path pack = null;
        Component selected = editors.getSelectedComponent();
        Path file = selected instanceof EditorTab tab ? tab.file() : selected instanceof FileTab tab ? tab.file() : null;
        if (file != null && ws(file) == resources) {
            pack = packOf(file);
        }
        if (pack == null && resourceTree.selected() != null) {
            pack = packOf(resourceTree.selected());
        }
        if (pack == null) {
            try {
                List<Path> packs = resources.packs();
                pack = packs.size() == 1 ? packs.getFirst() : null;
            } catch (IOException e) {
                // Falls through to the message below.
            }
        }
        if (pack == null) {
            error("Select a resource pack (or open one of its files) first.");
            return;
        }
        reloading = true;
        String folder = pack.getFileName().toString();
        status.setText("Reloading resources with " + folder + "…");
        game.enableResourcePack(folder).whenComplete((message, failure) -> SwingUtilities.invokeLater(() -> {
            reloading = false;
            status.setText(failure != null ? "Reload failed: " + cause(failure) : message);
        }));
    }

    public void reload() {
        if (inResourcePack()) {
            reloadResources();
            return;
        }
        if (reloading || !saveAll()) {
            return;
        }
        reloading = true;
        status.setText("Reloading data packs…");
        game.reload().whenComplete((messages, failure) -> SwingUtilities.invokeLater(() -> {
            reloading = false;
            if (failure != null) {
                List<String> held = game.conflicts();
                if (!held.isEmpty() && confirm("These files changed on the server since you last saw them, so yours were held back:\n" + String.join("\n", held.stream().limit(8).toList())
                        + "\n\nReplace the server's versions with yours, and reload?")) {
                    game.forceFlush().whenComplete((text, sent) -> SwingUtilities.invokeLater(this::reload));
                    return;
                }
                error("Reload failed: " + cause(failure));
                return;
            }
            reloadProblems = LogProblems.match(messages, resourceFiles());
            refreshProblems();
            if (messages.isEmpty()) {
                status.setText("Reloaded without errors.");
            } else {
                status.setText("Reloaded with " + messages.size() + " warning(s) or error(s).");
                bottom.setSelectedIndex(0);
            }
        }));
    }

    private Map<String, List<Path>> resourceFiles() {
        Map<String, List<Path>> files = new HashMap<>();
        try {
            for (Path pack : workspace.packs()) {
                try (Stream<Path> walk = Files.walk(pack)) {
                    walk.filter(Files::isRegularFile).forEach(file -> {
                        String id = PackWorkspace.resourceId(pack, file);
                        if (id != null) {
                            files.computeIfAbsent(id, k -> new ArrayList<>()).add(file);
                        }
                    });
                }
            }
        } catch (IOException e) {
            status.setText("Could not scan the packs: " + e.getMessage());
        }
        return files;
    }

    /** Looks through every resource pack for models and textures that are named but missing. */
    private void checkAssets() {
        status.setText("Checking assets…");
        Thread worker = new Thread(() -> {
            List<Problem> found = new ArrayList<>();
            int files = 0;
            try {
                for (Path pack : resources.packs()) {
                    Path assetsDir = pack.resolve("assets");
                    if (!Files.isDirectory(assetsDir)) {
                        continue;
                    }
                    List<Path> jsons;
                    try (java.util.stream.Stream<Path> walk = Files.walk(assetsDir)) {
                        jsons = walk.filter(f -> f.toString().endsWith(".json")).toList();
                    }
                    for (Path file : jsons) {
                        String path = file.toString().replace('\\', '/');
                        List<Problem> list;
                        if (path.contains("/models/")) {
                            list = me.m0dii.modules.datapack.AssetCheck.model(resources.read(file), assets::hasModel, assets::hasTexture);
                        } else if (path.contains("/blockstates/") || path.contains("/items/")) {
                            list = me.m0dii.modules.datapack.AssetCheck.modelReferences(resources.read(file), assets::hasModel);
                        } else {
                            continue;
                        }
                        files++;
                        for (Problem problem : list) {
                            found.add(problem.in(file.toString()));
                        }
                    }
                }
            } catch (IOException e) {
                found.add(new Problem(null, 0, 0, "Could not check assets: " + e.getMessage(), false));
            }
            int checked = files;
            SwingUtilities.invokeLater(() -> {
                assetProblems = found;
                refreshProblems();
                bottom.setSelectedIndex(0);
                status.setText("Checked " + checked + " resource file(s): " + (found.isEmpty() ? "nothing missing" : found.size() + " problem(s)"));
            });
        }, "m0-asset-check");
        worker.setDaemon(true);
        worker.start();
    }

    private void refreshProblems() {
        List<Problem> all = new ArrayList<>();
        EditorTab current = current();
        if (current != null) {
            all.addAll(current.problems());
        }
        tabs().stream().filter(t -> t != current).forEach(t -> all.addAll(t.problems()));
        all.addAll(reloadProblems);
        all.addAll(assetProblems);
        shownProblems = all;
        problemModel.setRowCount(0);
        for (Problem problem : all) {
            problemModel.addRow(new Object[]{problem.message(),
                    problem.file() == null ? "" : Path.of(problem.file()).getFileName(),
                    problem.file() == null ? "" : problem.line() + 1});
        }
        bottom.setTitleAt(0, all.isEmpty() ? "Problems" : "Problems (" + all.size() + ")");
    }

    private void jump(Problem problem) {
        if (problem.file() == null) {
            print(List.of(problem.message()));
            return;
        }
        openFile(Path.of(problem.file()));
        if (current() != null) {
            current().goTo(problem.line(), problem.column());
        }
    }

    private void runLine() {
        EditorTab tab = current();
        Mcfunction.Command command = tab != null && tab.isFunction() ? tab.commandAtCaret() : null;
        if (command == null) {
            status.setText("Put the cursor on a command in a function.");
        } else if (command.macro()) {
            status.setText("Macro lines need arguments, so they cannot be run on their own.");
        } else {
            game.run(List.of(command.text())).whenComplete(this::showLines);
        }
    }

    private void rollLoot() {
        EditorTab tab = current();
        if (tab == null || !tab.file().toString().replace('\\', '/').contains("/loot_table/")) {
            status.setText("Open a loot table (a .json file in a loot_table folder) to roll it.");
            return;
        }
        String name = tab.file().getFileName().toString();
        new LootRollDialog(frame, name, tab.text::getText, id -> {
            try {
                return game.dataText("loot_table", id).join();
            } catch (RuntimeException e) {
                return null;
            }
        }).setVisible(true);
    }

    private void formatJson() {
        EditorTab tab = current();
        if (tab == null || !tab.isJson()) {
            status.setText("Format JSON works on .json files.");
            return;
        }
        String problem = tab.formatJson();
        status.setText(problem == null ? "Formatted " + tab.file().getFileName() : problem);
    }

    private void insertCrosshair() {
        EditorTab tab = current();
        if (tab == null) {
            return;
        }
        game.crosshair().whenComplete((options, failure) -> SwingUtilities.invokeLater(() -> {
            if (options == null || options.isEmpty()) {
                status.setText(failure != null ? cause(failure) : "Look at a block or entity in the game first.");
                return;
            }
            JPopupMenu menu = new JPopupMenu();
            options.forEach(option -> menuItem(menu, option, () -> tab.insert(option)));
            Point caret = tab.text.getCaret().getMagicCaretPosition();
            menu.show(tab.text, caret == null ? 0 : caret.x, caret == null ? 0 : caret.y + 18);
        }));
    }

    private void xrayFromEditor() {
        EditorTab tab = current();
        if (tab != null && tab.isFunction()) {
            Mcfunction.Command command = tab.commandAtCaret();
            if (command != null) {
                var match = SelectorText.at(command.text(), tab.caretInCommand(command));
                if (match.isPresent()) {
                    selectorField.setText(match.get().selector());
                }
            }
        }
        xray(selectorField.getText());
    }

    private void xray(String selector) {
        if (selector.isBlank()) {
            status.setText("Type a selector, or put the cursor on a line that has one.");
            return;
        }
        game.xray(selector.strip()).whenComplete((lines, failure) -> {
            showLines(lines, failure);
            SwingUtilities.invokeLater(() -> setDrawing(failure == null && !lines.isEmpty() && lines.getFirst().contains(" matches ")));
        });
    }

    private void toggleDrawing() {
        if (drawing) {
            game.xrayOff().whenComplete((v, failure) -> SwingUtilities.invokeLater(() -> setDrawing(false)));
        } else {
            xrayFromEditor();
        }
    }

    private void setDrawing(boolean on) {
        drawing = on;
        drawButton.setText(on ? "Stop drawing" : "Draw in-game");
    }

    // ---- snippets ----

    private void showSnippets() {
        JPopupMenu menu = new JPopupMenu();
        Map<String, JMenu> groups = new java.util.LinkedHashMap<>();
        for (Snippets.Snippet snippet : Snippets.all()) {
            JMenu group = groups.computeIfAbsent(snippet.group(), name -> {
                JMenu created = new JMenu(name);
                menu.add(created);
                return created;
            });
            JMenuItem item = new JMenuItem(snippet.title());
            item.setToolTipText(snippet.description());
            item.addActionListener(e -> insertSnippet(snippet));
            group.add(item);
        }
        if (snippetsButton != null && snippetsButton.isShowing()) {
            menu.show(snippetsButton, 0, snippetsButton.getHeight());
        } else {
            menu.show(frame.getRootPane(), 120, 30);
        }
    }

    private void insertSnippet(Snippets.Snippet snippet) {
        EditorTab tab = current();
        if (tab == null) {
            status.setText("Open a function first.");
            return;
        }
        String here = functionId(tab.file());
        Map<String, JTextField> fields = new java.util.LinkedHashMap<>();
        List<Object> form = new ArrayList<>();
        form.add(snippet.description());
        for (Snippets.Param param : snippet.params()) {
            JTextField field = new JTextField(param.fallback().equals("@function") ? (here == null ? "namespace:path" : here)
                    : param.fallback(), 22);
            fields.put(param.name(), field);
            form.add(param.label());
            form.add(field);
        }
        if (!fields.isEmpty() && JOptionPane.showConfirmDialog(frame, form.toArray(), snippet.title(),
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) {
            return;
        }
        Map<String, String> values = new HashMap<>();
        fields.forEach((name, field) -> values.put(name, field.getText()));
        try {
            tab.insert(snippet.expand(values));
        } catch (IllegalArgumentException e) {
            error(e.getMessage());
        }
    }

    // ---- where a score changed ----

    private Path functionFile(String id) {
        int colon = id.indexOf(':');
        if (colon < 0) {
            return null;
        }
        try {
            for (Path pack : workspace.packs()) {
                Path file = pack.resolve("data").resolve(id.substring(0, colon)).resolve("function")
                        .resolve(id.substring(colon + 1) + ".mcfunction");
                if (Files.isRegularFile(file)) {
                    return file;
                }
            }
        } catch (IOException e) {
            return null;
        }
        return null;
    }

    /** The 0-based line of a function's command, or -1 when the file or command is not there. */
    private int lineOf(Path file, int index) {
        try {
            List<Mcfunction.Command> commands = Mcfunction.commands(workspace.read(file));
            return index >= 0 && index < commands.size() ? commands.get(index).line() : -1;
        } catch (IOException e) {
            return -1;
        }
    }

    private String describeSource(String source) {
        return sourceNames.computeIfAbsent(source, key -> {
            int hash = key.lastIndexOf('#');
            String id = hash < 0 ? key : key.substring(0, hash);
            int index = hash < 0 ? -1 : Integer.parseInt(key.substring(hash + 1));
            Path file = functionFile(id);
            int line = file == null ? -1 : lineOf(file, index);
            return line >= 0 ? id + "  line " + (line + 1) : id + "  command " + (index + 1) + (file == null ? " (not in your packs)" : "");
        });
    }

    private void openSource(String source) {
        int hash = source.lastIndexOf('#');
        String id = hash < 0 ? source : source.substring(0, hash);
        Path file = functionFile(id);
        if (file == null) {
            status.setText(id + " is not in your packs.");
            return;
        }
        openFile(file);
        int line = lineOf(file, hash < 0 ? -1 : Integer.parseInt(source.substring(hash + 1)));
        EditorTab tab = current();
        if (tab != null && line >= 0) {
            tab.goTo(line, 0);
        }
    }

    private void showLines(List<String> lines, Throwable failure) {
        SwingUtilities.invokeLater(() -> {
            print(failure != null ? List.of(cause(failure)) : lines);
            bottom.setSelectedIndex(1);
        });
    }

    private void print(List<String> lines) {
        lines.forEach(line -> output.append(line + "\n"));
        output.setCaretPosition(output.getDocument().getLength());
    }

    private void refreshWatch() {
        EditorTab tab = current();
        if (bottom.getSelectedIndex() != 2 || tab == null || !frame.isShowing()) {
            return;
        }
        String source = tab.text.getText();
        Set<String> objectives = referenced(OBJECTIVE, source);
        Set<String> storages = referenced(STORAGE, source);
        game.watch(objectives, storages).whenComplete((rows, failure) -> SwingUtilities.invokeLater(() -> {
            watchModel.setRowCount(0);
            if (rows != null) {
                rows.forEach(row -> watchModel.addRow(new Object[]{row.source(), row.key(), row.value()}));
            }
        }));
    }

    /** Names a function refers to: the first non-null group of every match. */
    static Set<String> referenced(Pattern pattern, String source) {
        Set<String> names = new LinkedHashSet<>();
        Matcher matcher = pattern.matcher(source);
        while (matcher.find()) {
            for (int group = 1; group <= matcher.groupCount(); group++) {
                if (matcher.group(group) != null) {
                    names.add(matcher.group(group));
                }
            }
        }
        return names;
    }

    private static DefaultTableModel readOnly(String... columns) {
        return new DefaultTableModel(columns, 0) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };
    }

    private static String cause(Throwable failure) {
        Throwable t = failure;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    private void error(String message) {
        JOptionPane.showMessageDialog(frame, message, "Datapack Editor", JOptionPane.ERROR_MESSAGE);
    }
}
