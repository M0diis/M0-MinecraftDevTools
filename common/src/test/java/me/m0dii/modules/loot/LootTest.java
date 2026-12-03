package me.m0dii.modules.loot;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.functions.SetItemCountFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.core.Holder;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProvider;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;
import net.minecraft.world.level.storage.loot.providers.number.ints.UniformGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LootTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static final String CHEST = """
            {
              "type": "minecraft:chest",
              "pools": [
                {
                  "rolls": {"type": "minecraft:uniform", "min": 2, "max": 4},
                  "bonus_rolls": 0.0,
                  "entries": [
                    {"type": "minecraft:item", "name": "minecraft:apple", "weight": 3,
                     "functions": [{"function": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 1, "max": 3}}]},
                    {"type": "minecraft:item", "name": "minecraft:stone", "weight": 1},
                    {"type": "minecraft:empty", "weight": 4}
                  ]
                }
              ]
            }""";

    // ---- analysing tables ----

    @Test
    void poolsRollsEntriesAndChancesAreRead() {
        LootAnalysis.Table table = LootAnalysis.parse(CHEST);
        assertEquals("minecraft:chest", table.type());
        LootAnalysis.Pool pool = table.pools().get(0);
        assertEquals(2, pool.rolls().min(), 0);
        assertEquals(4, pool.rolls().max(), 0);
        assertEquals(8, pool.totalWeight());
        assertEquals(3, pool.entries().size());
        LootAnalysis.Entry apple = pool.entries().get(0);
        assertEquals("apple", apple.name());
        assertEquals(3.0 / 8, apple.probability(), 1e-9);
        assertEquals("1-3", apple.count().text());
        // No count function means one.
        assertEquals("1", pool.entries().get(1).count().text());
        assertEquals("empty", pool.entries().get(2).kind());
    }

    @Test
    void whatATableGivesPerRollIsWorkedOut() {
        LootAnalysis.Expected expected = LootAnalysis.expected(LootAnalysis.parse(CHEST));
        // 3 rolls on average; an apple a 3rd of... 3/8 of them, 2 each on average.
        assertEquals(3 * (3.0 / 8) * 2, expected.perRoll().get("apple"), 1e-9);
        assertEquals(3 * (1.0 / 8), expected.perRoll().get("stone"), 1e-9);
        assertFalse(expected.approximate());
    }

    @Test
    void conditionsTagsAndBonusesMakeTheExpectationAGuess() {
        LootAnalysis.Expected conditional = LootAnalysis.expected(LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:bone",
                  "conditions": [{"condition": "minecraft:killed_by_player"}]}]}]}"""));
        assertTrue(conditional.approximate());
        assertEquals(1.0, conditional.perRoll().get("bone"), 1e-9);

        LootAnalysis.Expected tag = LootAnalysis.expected(LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "entries": [{"type": "minecraft:tag", "name": "minecraft:planks", "expand": true}]}]}"""));
        assertTrue(tag.approximate());
        assertTrue(tag.perRoll().containsKey("#planks"));

        LootAnalysis.Expected fortune = LootAnalysis.expected(LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:diamond",
                  "functions": [{"function": "minecraft:apply_bonus", "enchantment": "minecraft:fortune"}]}]}]}"""));
        assertTrue(fortune.approximate());
    }

    @Test
    void numberProvidersOfEveryKindAreUnderstood() {
        assertEquals("3", LootAnalysis.range(JsonOf.parse("3")).text());
        assertEquals("1-5", LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:uniform\",\"min\":1,\"max\":5}")).text());
        assertEquals("1-5", LootAnalysis.range(JsonOf.parse("{\"min\":1,\"max\":5}")).text());
        assertEquals("7", LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:constant\",\"value\":7}")).text());
        assertEquals("0-10", LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:binomial\",\"n\":10,\"p\":0.5}")).text());
        assertEquals("?", LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:score\",\"target\":\"this\"}")).text());
        assertEquals("1", LootAnalysis.range(null).text());
        // A uniform range of ranges.
        assertEquals("1-6", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:uniform\",\"min\":{\"type\":\"minecraft:constant\",\"value\":1},\"max\":6}")).text());
        assertEquals(3.0, LootAnalysis.range(JsonOf.parse("{\"min\":1,\"max\":5}")).average(), 1e-9);
    }

    @Test
    void arithmeticAndWeightedProvidersAreWorkedOut() {
        assertEquals("5-9", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:add\",\"inputs\":[{\"min\":1,\"max\":3},{\"min\":4,\"max\":6}]}")).text());
        assertEquals("4-18", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:mul\",\"inputs\":[{\"min\":1,\"max\":3},{\"min\":4,\"max\":6}]}")).text());
        assertEquals("2-4", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:avg\",\"inputs\":[{\"min\":1,\"max\":3},{\"min\":3,\"max\":5}]}")).text());
        assertEquals("3-5", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:max\",\"inputs\":[{\"min\":1,\"max\":3},{\"min\":3,\"max\":5}]}")).text());
        assertEquals("-2-2", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:sub\",\"left\":{\"min\":1,\"max\":3},\"right\":{\"min\":1,\"max\":3}}")).text());
        assertEquals("1-2", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:div\",\"left\":{\"min\":2,\"max\":4},\"right\":2}")).text());
        assertEquals("?", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:div\",\"left\":{\"min\":2,\"max\":4},\"right\":{\"min\":1,\"max\":2}}")).text());
        assertEquals("8", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:pow\",\"base\":2,\"exponent\":3}")).text());
        assertEquals("2-4", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:floor\",\"input\":{\"min\":2.5,\"max\":4.9}}")).text());
        assertEquals("-3--1", LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:negate\",\"input\":{\"min\":1,\"max\":3}}")).text());
        // A weighted list: 1 three times as often as 5, so the average is 2, not 3.
        LootAnalysis.Range weighted = LootAnalysis.range(JsonOf.parse(
                "{\"type\":\"minecraft:weighted_list\",\"distribution\":[{\"data\":1,\"weight\":3},{\"data\":5,\"weight\":1}]}"));
        assertEquals("1-5", weighted.text());
        assertEquals(2.0, weighted.average(), 1e-9);
        // Binomial: ten tries at one half is five on average.
        assertEquals(5.0, LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:binomial\",\"n\":10,\"p\":0.5}")).average(), 1e-9);
        // References to registered providers, scores and the like cannot be known from the table alone.
        assertEquals("?", LootAnalysis.range(JsonOf.parse("\"minecraft:compostable/low\"")).text());
        assertEquals("?", LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:add\",\"inputs\":[1,{\"type\":\"minecraft:storage\"}]}")).text());
        assertEquals("?", LootAnalysis.range(JsonOf.parse("{\"type\":\"minecraft:add\",\"inputs\":[]}")).text());
    }

    @Test
    void theGamesOwnModifierAndConditionShapesAreRead() {
        LootAnalysis.Table table = LootAnalysis.parse("""
                {"type": "minecraft:entity", "modifier": {"type": "minecraft:sequence", "functions": [{"type": "minecraft:explosion_decay"}]},
                 "pools": [{"rolls": 1, "condition": {"type": "minecraft:killed_by_player"}, "entries": [
                   {"type": "minecraft:item", "name": "minecraft:bone",
                    "condition": {"type": "minecraft:random_chance", "chance": 0.5},
                    "modifier": [
                      {"type": "minecraft:set_count", "count": {"type": "minecraft:uniform", "min": 0, "max": 2}},
                      {"type": "minecraft:enchanted_count_increase", "enchantment": "minecraft:looting"}]}]}]}""");
        assertEquals(List.of("lost in explosions"), table.functions());
        LootAnalysis.Pool pool = table.pools().get(0);
        assertEquals(List.of("killed by a player"), pool.conditions());
        LootAnalysis.Entry bone = pool.entries().get(0);
        assertEquals("0-2", bone.count().text());
        assertTrue(bone.bonus());
        assertEquals(List.of("chance 50%"), bone.conditions());
        assertTrue(LootAnalysis.expected(table).approximate());
        // A single function is also fine, and a name standing for a registered function shows as itself.
        LootAnalysis.Table single = LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:apple",
                  "modifier": "mymod:shiny"}]}]}""");
        assertEquals(List.of("mymod:shiny"), single.pools().get(0).entries().get(0).functions());
    }

    @Test
    void groupsAlternativesAndNestedEntriesKeepTheirShape() {
        LootAnalysis.Table table = LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "entries": [
                  {"type": "minecraft:alternatives", "children": [
                    {"type": "minecraft:item", "name": "minecraft:diamond", "conditions": [{"condition": "minecraft:random_chance", "chance": 0.25}]},
                    {"type": "minecraft:item", "name": "minecraft:coal"}]},
                  {"type": "minecraft:group", "weight": 3, "children": [
                    {"type": "minecraft:item", "name": "minecraft:stick"},
                    {"type": "minecraft:item", "name": "minecraft:string"}]}]}]}""");
        LootAnalysis.Pool pool = table.pools().get(0);
        assertEquals(0.25, pool.entries().get(0).probability(), 1e-9);
        assertEquals(0.75, pool.entries().get(1).probability(), 1e-9);
        assertEquals(2, pool.entries().get(0).children().size());
        assertEquals(List.of("chance 25%"), pool.entries().get(0).children().get(0).conditions());
        LootAnalysis.Expected expected = LootAnalysis.expected(table);
        // The group gives both its children whenever it is picked.
        assertEquals(0.75, expected.perRoll().get("stick"), 1e-9);
        assertEquals(0.75, expected.perRoll().get("string"), 1e-9);
        // The first alternative stands for the whole alternatives entry.
        assertEquals(0.25, expected.perRoll().get("diamond"), 1e-9);
    }

    @Test
    void conditionsAreDescribedInPlainWords() {
        assertEquals("killed by a player", LootAnalysis.describeCondition(JsonOf.object("{\"condition\":\"minecraft:killed_by_player\"}")));
        assertEquals("chance 12.5%", LootAnalysis.describeCondition(JsonOf.object("{\"condition\":\"minecraft:random_chance\",\"chance\":0.125}")));
        assertEquals("not (survives explosions)", LootAnalysis.describeCondition(JsonOf.object(
                "{\"condition\":\"minecraft:inverted\",\"term\":{\"condition\":\"minecraft:survives_explosion\"}}")));
        assertEquals("any of (killed by a player, survives explosions)", LootAnalysis.describeCondition(JsonOf.object(
                "{\"condition\":\"minecraft:any_of\",\"terms\":[{\"condition\":\"minecraft:killed_by_player\"},{\"condition\":\"minecraft:survives_explosion\"}]}")));
        assertEquals("some thing", LootAnalysis.describeCondition(JsonOf.object("{\"condition\":\"mod:some_thing\"}")).replace("mod:", ""));
    }

    @Test
    void setCountThatAddsIsAddedToTheCount() {
        LootAnalysis.Table table = LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "entries": [{"type": "minecraft:item", "name": "minecraft:gold_nugget", "functions": [
                  {"function": "minecraft:set_count", "count": 2},
                  {"function": "minecraft:set_count", "count": {"min": 1, "max": 3}, "add": true}]}]}]}""");
        assertEquals("3-5", table.pools().get(0).entries().get(0).count().text());
    }

    @Test
    void garbageDoesNotBreakTheReader() {
        assertTrue(LootAnalysis.parse("[]").pools().isEmpty());
        assertTrue(LootAnalysis.parse("{}").pools().isEmpty());
        assertEquals(1, LootAnalysis.parse("{\"pools\":[{}]}").pools().size());
        assertEquals(1, LootAnalysis.parse("{\"pools\":[{\"entries\":[{}]}, 5, \"x\"]}").pools().size());
    }

    // ---- the real codec ----

    @Test
    void aTableBuiltInCodeSurvivesTheGameCodecIntoTheAnalysis() {
        LootTable table = LootTable.lootTable().setParamSet(LootContextParamSets.CHEST)
                .withPool(LootPool.lootPool().setRolls(between(2, 4))
                        .add(LootItem.lootTableItem(Items.APPLE).setWeight(3)
                                .apply(SetItemCountFunction.setCount(between(1, 3))))
                        .add(LootItem.lootTableItem(Items.STONE).setWeight(1)))
                .build();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, RegistryAccess.EMPTY);
        String json = LootTable.DIRECT_CODEC.encodeStart(ops, table).getOrThrow(IllegalStateException::new).toString();

        LootAnalysis.Table read = LootAnalysis.parse(json);

        assertEquals("minecraft:chest", read.type());
        LootAnalysis.Pool pool = read.pools().get(0);
        assertEquals("2-4", pool.rolls().text());
        assertEquals("apple", pool.entries().get(0).name());
        assertEquals(0.75, pool.entries().get(0).probability(), 1e-9);
        assertEquals("1-3", pool.entries().get(0).count().text());
        assertEquals("stone", pool.entries().get(1).name());
        // Three rolls of a three-in-four apple pick worth two each.
        assertEquals(3 * 0.75 * 2, LootAnalysis.expected(read).perRoll().get("apple"), 1e-9);
    }

    private static Holder<ContextIntProvider> between(int min, int max) {
        return Holder.direct(new UniformGenerator(ContextIntProviders.exactly(min), ContextIntProviders.exactly(max)));
    }

    // ---- statistics ----

    @Test
    void statsCountTotalsChancesAndExtremes() {
        LootStats stats = new LootStats();
        stats.addRoll(Map.of("minecraft:apple", 3, "minecraft:stone", 1));
        stats.addRoll(Map.of("minecraft:apple", 1));
        stats.addRoll(Map.of());
        stats.addRoll(Map.of("minecraft:apple", 5));

        assertEquals(4, stats.rolls());
        assertEquals(1, stats.emptyRolls());
        assertEquals(10, stats.totalItems());
        LootStats.Line apple = stats.lines().get(0);
        assertEquals("minecraft:apple", apple.item());
        assertEquals(9, apple.total());
        assertEquals(3, apple.rollsWith());
        assertEquals(1, apple.minPerRoll());
        assertEquals(5, apple.maxPerRoll());
        assertEquals(9.0 / 4, apple.averagePerRoll(4), 1e-9);
        assertEquals(0.75, apple.chance(4), 1e-9);
        assertEquals("minecraft:stone", stats.lines().get(1).item());
    }

    @Test
    void statsIgnoreNonsenseAndStartEmpty() {
        LootStats stats = new LootStats();
        assertTrue(stats.lines().isEmpty());
        stats.addRoll(Map.of("minecraft:apple", 0));
        assertEquals(1, stats.rolls());
        assertEquals(0, stats.totalItems());
        assertEquals(0, new LootStats.Line("x", 0, 0, 0, 0).averagePerRoll(0), 0);
        assertTrue(Double.isNaN(LootStats.deviation(1, 0)));
        assertEquals(0.5, LootStats.deviation(3, 2), 1e-9);
    }

    @Test
    void manyRollsConvergeOnTheExpectation() {
        // The expectation maths and the stats agree on a table whose roll is easy to simulate by hand.
        LootAnalysis.Expected expected = LootAnalysis.expected(LootAnalysis.parse(CHEST));
        LootStats stats = new LootStats();
        java.util.Random random = new java.util.Random(7);
        for (int i = 0; i < 20_000; i++) {
            int rolls = 2 + random.nextInt(3);
            Map<String, Integer> given = new java.util.HashMap<>();
            for (int r = 0; r < rolls; r++) {
                int pick = random.nextInt(8);
                if (pick < 3) {
                    given.merge("minecraft:apple", 1 + random.nextInt(3), Integer::sum);
                } else if (pick < 4) {
                    given.merge("minecraft:stone", 1, Integer::sum);
                }
            }
            stats.addRoll(given);
        }
        for (LootStats.Line line : stats.lines()) {
            double simulated = line.averagePerRoll(stats.rolls());
            double predicted = expected.perRoll().get(LootAnalysis.shorten(line.item()));
            assertEquals(0, LootStats.deviation(simulated, predicted), 0.03, line.item());
        }
    }

    // ---- text ----

    @Test
    void theStructureReadsAsIndentedRows() {
        List<String> rows = LootFormat.structure(LootAnalysis.parse(CHEST));
        assertEquals("Pool 1: rolls 2-4", rows.get(0));
        assertTrue(rows.get(1).contains(" 37.5%"), rows.get(1));
        assertTrue(rows.get(1).contains("apple"), rows.get(1));
        assertTrue(rows.get(1).contains("x1-3"), rows.get(1));
        assertTrue(rows.get(3).contains("nothing"), rows.get(3));
        assertEquals(List.of("This table gives nothing: it has no pools."), LootFormat.structure(LootAnalysis.Table.EMPTY));
    }

    @Test
    void conditionsAndChildrenShowInTheRows() {
        List<String> rows = LootFormat.structure(LootAnalysis.parse("""
                {"pools": [{"rolls": 1, "conditions": [{"condition": "minecraft:killed_by_player"}], "entries": [
                  {"type": "minecraft:alternatives", "children": [
                    {"type": "minecraft:item", "name": "minecraft:diamond", "conditions": [{"condition": "minecraft:random_chance", "chance": 0.5}]}]}]}]}"""));
        assertTrue(rows.get(0).contains("only if killed by a player"), rows.get(0));
        assertTrue(rows.get(1).contains("the first of these that applies"), rows.get(1));
        assertTrue(rows.get(2).startsWith("      "), rows.get(2));
        assertTrue(rows.get(2).contains("only if chance 50%"), rows.get(2));
    }

    @Test
    void theSimulationTableLinesUpWithTheExpectation() {
        List<LootPayloads.StatLine> stats = List.of(new LootPayloads.StatLine("minecraft:apple", 900, 400, 1, 6),
                new LootPayloads.StatLine("minecraft:stone", 100, 100, 1, 1));
        List<String> rows = LootFormat.simulation(stats, 1000, 250, Map.of("apple", 0.9));
        assertEquals("1000 rolls, 250 gave nothing (25.0%)", rows.get(0));
        assertTrue(rows.get(1).startsWith("item"), rows.get(1));
        assertTrue(rows.get(2).contains("apple"), rows.get(2));
        assertTrue(rows.get(2).contains("0.900"), rows.get(2));
        assertTrue(rows.get(2).contains("40.0%"), rows.get(2));
        assertTrue(rows.get(2).contains("1-6"), rows.get(2));
        assertTrue(rows.get(3).trim().endsWith("-"), rows.get(3));
        assertEquals(List.of("Not rolled yet. Press Roll."), LootFormat.simulation(List.of(), 0, 0, Map.of()));
        assertEquals("Nothing came out.", LootFormat.simulation(List.of(), 10, 10, Map.of()).get(1));
    }

    // ---- the wire ----

    @Test
    void theRequestSurvivesTheNetwork() {
        LootPayloads.RequestPayload sent = new LootPayloads.RequestPayload(LootPayloads.Action.ENTITY, "id",
                new BlockPos(-5, 70, 12), 99, 1234, true, false);
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        LootPayloads.RequestPayload.CODEC.encode(buf, sent);
        assertEquals(sent, LootPayloads.RequestPayload.CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
    }

    @Test
    void aHostileRequestIsClamped() {
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        buf.writeVarInt(99);
        buf.writeUtf("x", 256);
        buf.writeBlockPos(BlockPos.ZERO);
        buf.writeVarInt(0);
        buf.writeVarInt(Integer.MAX_VALUE);
        buf.writeBoolean(false);
        buf.writeBoolean(false);
        LootPayloads.RequestPayload read = LootPayloads.RequestPayload.CODEC.decode(buf);
        assertEquals(LootPayloads.Action.ENTITY, read.action());
        assertEquals(LootPayloads.MAX_ROLLS, read.rolls());
    }

    @Test
    void theReplySurvivesTheNetwork() {
        LootPayloads.ReplyPayload sent = new LootPayloads.ReplyPayload("note", "block", "minecraft:blocks/stone",
                CHEST, 1000, 250, List.of(new LootPayloads.StatLine("minecraft:apple", 900, 400, 1, 6)),
                List.of("minecraft:a", "minecraft:b"));
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        LootPayloads.ReplyPayload.CODEC.encode(buf, sent);
        assertEquals(sent, LootPayloads.ReplyPayload.CODEC.decode(buf));
        assertEquals(0, buf.readableBytes());
        assertNotNull(LootPayloads.ReplyPayload.error("x"));
    }

    /** Tiny helpers so the tests can write JSON inline. */
    private static final class JsonOf {
        static JsonElement parse(String json) {
            return com.google.gson.JsonParser.parseString(json);
        }

        static com.google.gson.JsonObject object(String json) {
            return parse(json).getAsJsonObject();
        }
    }
}
