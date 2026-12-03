package me.m0dii.modules.schematics.verify;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Which blocks count as "the same" when a build is checked: groups of blocks that may stand in for each other
 * (cobblestone for stone, any glass for glass), and block state properties that are never compared (a lit furnace
 * is still the furnace). The rules are written one per line, so that they can be kept in a file and edited by hand:
 * <pre>
 * # a comment
 * group stone cobblestone andesite
 * ignore powered lit waterlogged
 * </pre>
 */
public final class BlockEquivalence {
    public static final BlockEquivalence NONE = new BlockEquivalence();

    /** Union-find over blocks: each block points toward the representative of its group. */
    private final Map<Block, Block> parent = new HashMap<>();
    private final Set<String> ignoredProperties = new TreeSet<>();
    /** The groups as written, in order, so that they can be listed and saved. */
    private final List<List<Block>> groups = new ArrayList<>();

    public boolean isEmpty() {
        return groups.isEmpty() && ignoredProperties.isEmpty();
    }

    private Block find(Block block) {
        Block root = block;
        while (parent.containsKey(root) && parent.get(root) != root) {
            root = parent.get(root);
        }
        return root;
    }

    /** Whether two blocks are the same block or in the same group. */
    public boolean sameBlock(Block a, Block b) {
        return a == b || (!parent.isEmpty() && find(a) == find(b) && parent.containsKey(a) && parent.containsKey(b));
    }

    /** Makes every one of the blocks stand in for the others. */
    public void addGroup(List<Block> blocks) {
        List<Block> distinct = blocks.stream().distinct().toList();
        if (distinct.size() < 2) {
            throw new IllegalArgumentException("A group needs at least two different blocks.");
        }
        for (Block block : distinct) {
            parent.putIfAbsent(block, block);
        }
        Block head = find(distinct.getFirst());
        for (Block block : distinct) {
            Block root = find(block);
            if (root != head) {
                parent.put(root, head);
            }
        }
        groups.add(new ArrayList<>(distinct));
    }

    /** Takes a block out of every group it is in. */
    public boolean removeBlock(Block block) {
        boolean found = false;
        for (List<Block> group : groups) {
            found |= group.remove(block);
        }
        groups.removeIf(group -> group.size() < 2);
        rebuild();
        return found;
    }

    public void ignoreProperty(String name, boolean ignore) {
        if (ignore) {
            ignoredProperties.add(name.toLowerCase(Locale.ROOT));
        } else {
            ignoredProperties.remove(name.toLowerCase(Locale.ROOT));
        }
    }

    public Set<String> ignoredProperties() {
        return Set.copyOf(ignoredProperties);
    }

    public List<List<Block>> groups() {
        return groups.stream().map(List::copyOf).toList();
    }

    public void clear() {
        groups.clear();
        ignoredProperties.clear();
        parent.clear();
    }

    private void rebuild() {
        List<List<Block>> kept = new ArrayList<>(groups);
        parent.clear();
        groups.clear();
        kept.forEach(this::addGroup);
    }

    /** Whether the block in the world is acceptable where the schematic has {@code expected}. */
    public boolean matches(BlockState expected, BlockState actual) {
        if (expected == actual) {
            return true;
        }
        if (expected.isAir() || actual.isAir()) {
            return expected.isAir() && actual.isAir();
        }
        if (expected.getBlock() != actual.getBlock()) {
            // Different blocks that stand in for each other have different properties; only the block matters.
            return sameBlock(expected.getBlock(), actual.getBlock());
        }
        if (ignoredProperties.isEmpty()) {
            return false;
        }
        for (Property<?> property : expected.getProperties()) {
            if (!ignoredProperties.contains(property.getName().toLowerCase(Locale.ROOT))
                    && !expected.getValue(property).equals(actual.getValue(property))) {
                return false;
            }
        }
        return true;
    }

    // ---- text form ----

    public List<String> toLines() {
        List<String> lines = new ArrayList<>();
        for (List<Block> group : groups) {
            lines.add("group " + String.join(" ", group.stream().map(BlockEquivalence::name).toList()));
        }
        if (!ignoredProperties.isEmpty()) {
            lines.add("ignore " + String.join(" ", ignoredProperties));
        }
        return lines;
    }

    /** Reads the text form. Lines that cannot be read are collected in {@code problems} and skipped. */
    public static BlockEquivalence parse(List<String> lines, List<String> problems) {
        BlockEquivalence result = new BlockEquivalence();
        for (String raw : lines) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] words = line.split("[\\s,]+");
            if (words.length < 2) {
                problems.add("Cannot read: " + line);
                continue;
            }
            switch (words[0].toLowerCase(Locale.ROOT)) {
                case "group" -> {
                    List<Block> blocks = new ArrayList<>();
                    for (int i = 1; i < words.length; i++) {
                        Block block = block(words[i]);
                        if (block == null) {
                            problems.add("Unknown block: " + words[i]);
                        } else {
                            blocks.add(block);
                        }
                    }
                    if (blocks.stream().distinct().count() >= 2) {
                        result.addGroup(blocks);
                    } else {
                        problems.add("A group needs two known blocks: " + line);
                    }
                }
                case "ignore" -> {
                    for (int i = 1; i < words.length; i++) {
                        result.ignoreProperty(words[i], true);
                    }
                }
                default -> problems.add("Cannot read: " + line);
            }
        }
        return result;
    }

    public static Block block(String id) {
        Identifier identifier = Identifier.tryParse(id.contains(":") ? id : "minecraft:" + id);
        if (identifier == null) {
            return null;
        }
        return BuiltInRegistries.BLOCK.getOptional(identifier).orElse(null);
    }

    public static String name(Block block) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(block);
        return key.getNamespace().equals("minecraft") ? key.getPath() : key.toString();
    }
}
