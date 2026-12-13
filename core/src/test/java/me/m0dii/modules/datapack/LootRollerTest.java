package me.m0dii.modules.datapack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LootRollerTest {
    private static final String TABLE = """
            {"pools":[
              {"rolls":2,"entries":[
                {"type":"minecraft:item","name":"minecraft:diamond","weight":1,"functions":[{"function":"minecraft:set_count","count":{"min":1,"max":3}}]},
                {"type":"minecraft:item","name":"minecraft:stick","weight":3}]},
              {"rolls":1,"conditions":[{"condition":"minecraft:random_chance","chance":0.5}],
               "entries":[{"type":"minecraft:item","name":"minecraft:apple"}]}]}
            """;

    @Test
    void weightsAndChancesFollowTheTable() {
        LootRoller.Summary s = LootRoller.simulate(TABLE, id -> null, 20000, 7);
        assertNull(s.error());
        // 2 rolls per table, stick is 3 of 4 entries.
        assertEquals(30000, s.totals().get("minecraft:stick"), 800);
        // Diamond: 2 rolls * 1/4 * average count 2.
        assertEquals(20000, s.totals().get("minecraft:diamond"), 800);
        assertEquals(10000, s.totals().get("minecraft:apple"), 400);
        assertEquals(0, s.empty());
    }

    @Test
    void sameSeedGivesTheSameResult() {
        var a = LootRoller.simulate(TABLE, id -> null, 500, 3);
        var b = LootRoller.simulate(TABLE, id -> null, 500, 3);
        assertEquals(a.totals(), b.totals());
    }

    @Test
    void nestedTablesAndAlternativesWork() {
        String outer = """
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:alternatives","children":[
                  {"type":"minecraft:item","name":"minecraft:gold_ingot","conditions":[{"condition":"minecraft:random_chance","chance":0}]},
                  {"type":"minecraft:loot_table","value":"a:inner"}]}]}]}
                """;
        String inner = "{\"pools\":[{\"rolls\":1,\"entries\":[{\"type\":\"minecraft:item\",\"name\":\"minecraft:bread\"}]}]}";
        var s = LootRoller.simulate(outer, id -> id.equals("a:inner") ? inner : null, 100, 1);
        assertEquals(100L, s.totals().get("minecraft:bread"));
        assertFalse(s.totals().containsKey("minecraft:gold_ingot"));
    }

    @Test
    void badJsonIsReported() {
        assertNotNull(LootRoller.simulate("{", id -> null, 1, 1).error());
    }
}
