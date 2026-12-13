package me.m0dii.modules.selectorxray;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.selector.EntitySelector;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Asks the game's own selector engine, one condition at a time, why each nearby entity does or does not match.
 * Server side only, so a dedicated server can answer it; the picture is drawn by {@link SelectorXrayModule}.
 */
public final class SelectorXrayEvaluator {
    private static final int NEARBY = 48;
    private static final int MAX_CANDIDATES = 200;

    private SelectorXrayEvaluator() {
    }

    /** One entity as it was at the last evaluation. */
    public record Seen(int id, String name, AABB box, boolean matched, List<String> failed) {
    }

    /** The result of one evaluation; {@code max}/{@code min} are negative and {@code volume} null when unused. */
    public record Result(String selector, Vec3 origin, double min, double max, AABB volume, List<Seen> seen,
                         int matched) {
    }

    public static Result evaluate(MinecraftServer server, ServerPlayer player, String text) throws CommandSyntaxException {
        SelectorText parsed = SelectorText.parse(text)
                .orElseThrow(() -> new IllegalArgumentException("Not a selector: " + text));
        CommandSourceStack source = server.createCommandSourceStack().withEntity(player).withLevel(player.level())
                .withPosition(player.position()).withRotation(player.getRotationVector());
        Set<Entity> matched = new LinkedHashSet<>(find(source, text));

        List<SelectorProbes.Probe> probes = SelectorProbes.probes(parsed);
        List<Set<Entity>> passing = new ArrayList<>(probes.size());
        for (SelectorProbes.Probe probe : probes) {
            passing.add(new HashSet<>(find(source, probe.selector())));
        }

        Vec3 origin = new Vec3(coordinate(parsed, "x", player.getX()), coordinate(parsed, "y", player.getY()),
                coordinate(parsed, "z", player.getZ()));
        Set<Entity> candidates = new LinkedHashSet<>(matched);
        player.level().getEntitiesOfClass(Entity.class, player.getBoundingBox().inflate(NEARBY)).stream()
                .sorted(Comparator.comparingDouble(player::distanceToSqr))
                .limit(MAX_CANDIDATES)
                .forEach(candidates::add);

        var failures = SelectorProbes.failures(List.copyOf(candidates), probes, passing);
        List<Seen> seen = new ArrayList<>(failures.size());
        failures.forEach((entity, failed) -> {
            boolean selected = matched.contains(entity);
            List<String> reasons = selected ? List.of()
                    : failed.isEmpty() ? List.of("cut by limit/sort") : failed;
            seen.add(new Seen(entity.getId(), entity.getName().getString(), entity.getBoundingBox(), selected, reasons));
        });

        double min = -1;
        double max = -1;
        for (SelectorText.Option option : parsed.options()) {
            if (option.name().equals("distance")) {
                int dots = option.value().indexOf("..");
                String low = dots < 0 ? option.value() : option.value().substring(0, dots);
                String high = dots < 0 ? option.value() : option.value().substring(dots + 2);
                min = low.isEmpty() ? -1 : Double.parseDouble(low);
                max = high.isEmpty() ? -1 : Double.parseDouble(high);
            }
        }
        return new Result(text, origin, min, max, volume(parsed, origin), List.copyOf(seen), matched.size());
    }

    private static List<? extends Entity> find(CommandSourceStack source, String text) throws CommandSyntaxException {
        StringReader reader = new StringReader(text);
        EntitySelector selector = EntityArgument.entities().parse(reader, source);
        if (reader.canRead()) {
            throw new IllegalArgumentException("Unexpected text after the selector: " + reader.getRemaining());
        }
        return selector.findEntities(source);
    }

    private static double coordinate(SelectorText selector, String name, double fallback) {
        return selector.options().stream().filter(o -> o.name().equals(name)).findFirst()
                .map(o -> Double.parseDouble(o.value())).orElse(fallback);
    }

    /** The box of {@code dx/dy/dz}, built the way vanilla builds it; null without any of them. */
    private static AABB volume(SelectorText selector, Vec3 origin) {
        if (selector.options().stream().noneMatch(o -> o.name().startsWith("d") && o.name().length() == 2)) {
            return null;
        }
        double dx = coordinate(selector, "dx", 0);
        double dy = coordinate(selector, "dy", 0);
        double dz = coordinate(selector, "dz", 0);
        return new AABB(origin.x + Math.min(0, dx), origin.y + Math.min(0, dy), origin.z + Math.min(0, dz),
                origin.x + Math.max(0, dx) + 1, origin.y + Math.max(0, dy) + 1, origin.z + Math.max(0, dz) + 1);
    }


    /** What goes over the wire: plain numbers instead of the game's vector types. */
    public record Wire(String selector, double[] origin, double min, double max, double[] volume, List<WireSeen> seen, int matched) {
    }

    public record WireSeen(int id, String name, double[] box, boolean matched, List<String> failed) {
    }

    private static double[] box(AABB b) {
        return b == null ? null : new double[]{b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ};
    }

    private static AABB box(double[] v) {
        return v == null ? null : new AABB(v[0], v[1], v[2], v[3], v[4], v[5]);
    }

    public static Wire toWire(Result r) {
        return new Wire(r.selector(), new double[]{r.origin().x, r.origin().y, r.origin().z}, r.min(), r.max(), box(r.volume()),
                r.seen().stream().map(s -> new WireSeen(s.id(), s.name(), box(s.box()), s.matched(), s.failed())).toList(), r.matched());
    }

    public static Result fromWire(Wire w) {
        return new Result(w.selector(), new Vec3(w.origin()[0], w.origin()[1], w.origin()[2]), w.min(), w.max(), box(w.volume()),
                w.seen().stream().map(s -> new Seen(s.id(), s.name(), box(s.box()), s.matched(), s.failed())).toList(), w.matched());
    }

    /** The lines the editor shows for a result. */
    public static List<String> describe(Result evaluated) {
        List<String> lines = new ArrayList<>();
        lines.add(evaluated.selector() + " matches " + evaluated.matched() + " entit" + (evaluated.matched() == 1 ? "y" : "ies") + ".");
        evaluated.seen().stream().filter(Seen::matched).limit(15)
                .forEach(seen -> lines.add("  + " + seen.name()));
        evaluated.seen().stream().filter(seen -> !seen.matched()).limit(15)
                .forEach(seen -> lines.add("  - " + seen.name() + ": fails " + String.join(", ", seen.failed())));
        return lines;
    }
}
