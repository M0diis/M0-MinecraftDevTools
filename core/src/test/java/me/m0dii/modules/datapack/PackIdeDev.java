package me.m0dii.modules.datapack;

import me.m0dii.modules.datapack.ui.IdeWindow;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Opens the datapack editor on its own, without Minecraft: {@code ./gradlew :core:runPackIde}. It works on the
 * editor's showcase packs, written to {@code core/build/packide-dev}, and a stand-in game that answers every question
 * with "nothing" (no world, so no command checking, registries or scores). The UI is what is being tried here.
 *
 * <p>Pass {@code --snapshot <file.png>} to write a picture of the window and exit, for checking a change without
 * looking at the screen. {@code --open <path inside the datapack>} opens a file first (for example
 * {@code data/m0_showcase/recipe/x.json}) and {@code --bottom <tab>} selects a tab of the bottom panel.
 */
public final class PackIdeDev {
    private PackIdeDev() {
    }

    public static void main(String[] args) throws Exception {
        System.setProperty("m0dev.packide.dev", "true");
        Path root = Path.of(System.getProperty("m0dev.packide.dir", "build/packide-dev")).toAbsolutePath();
        Path datapacks = root.resolve("datapacks");
        Path resources = root.resolve("resourcepacks");
        var packs = ShowcasePacks.build(100, 0, 90, 0, 4900);
        write(datapacks.resolve(ShowcasePacks.NAME), packs.datapack());
        write(resources.resolve(ShowcasePacks.NAME), packs.resourcePack());

        DatapackGame game = standIn(datapacks, resources);
        String snapshot = null;
        String open = null;
        String bottom = null;
        for (int i = 0; i + 1 < args.length; i++) {
            switch (args[i]) {
                case "--snapshot" -> snapshot = args[i + 1];
                case "--open" -> open = args[i + 1];
                case "--bottom" -> bottom = args[i + 1];
                default -> {
                }
            }
        }
        String shot = snapshot;
        String openPath = open;
        String bottomTab = bottom;
        SwingUtilities.invokeAndWait(() -> {
            IdeWindow window = IdeWindow.show(game);
            if (openPath != null) {
                for (String file : openPath.split(",")) {
                    window.openFile(datapacks.resolve(ShowcasePacks.NAME).resolve(file.trim()));
                }
            }
            if (bottomTab != null) {
                window.showBottomTab(bottomTab);
            }
            if (shot != null) {
                new javax.swing.Timer(2500, e -> {
                    try {
                        javax.imageio.ImageIO.write(window.snapshot(), "png", new java.io.File(shot));
                    } catch (IOException ex) {
                        ex.printStackTrace();
                    }
                    System.exit(0);
                }) {{
                    setRepeats(false);
                    start();
                }};
            }
        });
    }

    private static void write(Path folder, Map<String, byte[]> files) throws IOException {
        for (var entry : files.entrySet()) {
            Path file = folder.resolve(entry.getKey());
            Files.createDirectories(file.getParent());
            // Keep edits made in an earlier run.
            if (!Files.exists(file)) {
                Files.write(file, entry.getValue());
            }
        }
    }

    private static DatapackGame standIn(Path datapacks, Path resources) {
        InvocationHandler handler = (proxy, method, args) -> answer(method, args, datapacks, resources, proxy);
        return (DatapackGame) Proxy.newProxyInstance(DatapackGame.class.getClassLoader(), new Class<?>[]{DatapackGame.class}, handler);
    }

    @SuppressWarnings("unchecked")
    private static Object answer(Method method, Object[] args, Path datapacks, Path resources, Object proxy) throws Throwable {
        switch (method.getName()) {
            case "datapacksDir":
                return datapacks;
            case "resourcePacksDir":
                return resources;
            case "worldName":
                return "Stand-in world";
            case "packFormat":
                return new int[]{100, 0};
            case "resourcePackFormat":
                return new int[]{90, 0};
            case "check":
                return CompletableFuture.completedFuture(((List<String>) args[0]).stream().map(c -> (DatapackGame.Error) null).toList());
            case "registryNames":
                return List.of("minecraft:item", "minecraft:block", "minecraft:entity_type");
            case "registryIds":
                return List.of("minecraft:stone", "minecraft:dirt", "minecraft:diamond");
            case "profiling", "profile":
                return CompletableFuture.completedFuture(DatapackGame.Profile.EMPTY);
            case "assetBytes", "dataBytes", "dataText", "enableResourcePack", "resourcePackState":
                return CompletableFuture.failedFuture(new IllegalStateException("No game running"));
            case "elementsDir":
                return "data";
            default:
                break;
        }
        if (method.isDefault()) {
            return InvocationHandler.invokeDefault(proxy, method, args);
        }
        Class<?> type = method.getReturnType();
        if (type == CompletableFuture.class) {
            String generic = method.getGenericReturnType().getTypeName();
            return CompletableFuture.completedFuture(generic.contains("List") ? List.of() : generic.contains("Void") ? null : "");
        }
        if (type == List.class) {
            return List.of();
        }
        if (type == boolean.class) {
            return false;
        }
        return null;
    }
}
