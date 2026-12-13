package me.m0dii.modules.selectorxray;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SelectorTextTest {

    @Test
    void splitsOptionsWithoutBreakingNbtOrStrings() {
        SelectorText selector = SelectorText.parse("@e[type=zombie,nbt={Tags:[\"a,b]\"],A:1b},name=\"x,y\"]").orElseThrow();

        assertEquals('e', selector.variable());
        assertEquals(List.of("type", "nbt", "name"), selector.options().stream().map(SelectorText.Option::name).toList());
        assertEquals("{Tags:[\"a,b]\"],A:1b}", selector.options().get(1).value());
    }

    @Test
    void rejectsWhatIsNotOneSelector() {
        assertTrue(SelectorText.parse("steve").isEmpty());
        assertTrue(SelectorText.parse("@e[type=pig").isEmpty());
        assertTrue(SelectorText.parse("@e[type=pig] extra").isEmpty());
        assertTrue(SelectorText.parse("@e[broken]").isEmpty());
    }

    @Test
    void findsTheSelectorAtTheCursor() {
        String line = "execute as @a[tag=x] at @s run tp @e[limit=1] ~ ~ ~";

        assertEquals(3, SelectorText.find(line).size());
        assertEquals("@s", SelectorText.at(line, 25).orElseThrow().selector());
        assertEquals("@a[tag=x]", SelectorText.at(line, 0).orElseThrow().selector());
        assertTrue(SelectorText.find("say mail@example.org").isEmpty());
    }

    @Test
    void buildsOneProbePerConditionKeepingTheOrigin() {
        SelectorText selector = SelectorText.parse("@a[x=1,distance=..5,dx=2,dy=3,tag=a,tag=!b,limit=1,sort=nearest]").orElseThrow();

        List<SelectorProbes.Probe> probes = SelectorProbes.probes(selector);

        assertEquals(List.of("is a player", "dx=2,dy=3", "distance=..5", "tag=a", "tag=!b"),
                probes.stream().map(SelectorProbes.Probe::label).toList());
        assertEquals("@e[x=1,distance=..5]", probes.get(2).selector());
        assertEquals("@e[x=1,tag=!b]", probes.get(4).selector());
    }

    @Test
    void reportsWhichProbesMissedEachCandidate() {
        List<SelectorProbes.Probe> probes = List.of(new SelectorProbes.Probe("a", ""), new SelectorProbes.Probe("b", ""));

        var failures = SelectorProbes.failures(List.of(1, 2), probes, List.of(Set.of(1, 2), Set.of(1)));

        assertEquals(List.of(), failures.get(1));
        assertEquals(List.of("b"), failures.get(2));
    }
}
