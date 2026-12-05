package me.m0dii.modules.packets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacketToolsTest {
    private static PacketLog sample() {
        PacketLog log = new PacketLog(50);
        log.setRecording(true);
        log.add(PacketLog.Direction.OUT, "play", "ServerboundSetCarriedItemPacket", "slot=4",
                List.of(new PacketLog.Field(0, "slot", "4")), 1000, 12);
        log.add(PacketLog.Direction.IN, "configuration", "ClientboundCustomPayloadPacket", "channel=fabric:test",
                List.of(new PacketLog.Field(0, "channel", "fabric:test"), new PacketLog.Field(1, "size", "9")), 1500, -1);
        log.add(PacketLog.Direction.OUT, "play", "ServerboundSetCarriedItemPacket", "slot=5",
                List.of(new PacketLog.Field(0, "slot", "5")), 2500, 12);
        return log;
    }

    @Test
    void fieldFilterMatchesFieldNameAndValue() {
        PacketLog log = sample();
        assertEquals(1, log.snapshot("slot:4", true, true, false).size());
        assertEquals(2, log.snapshot("-slot:4", true, true, false).size());
        assertEquals(1, log.snapshot("channel:fabric", true, true, false).size());
        assertEquals(1, log.snapshot("phase:config", true, true, false).size());
        assertEquals(2, log.snapshot("dir:out", true, true, false).size());
    }

    @Test
    void plainWordsWithColonsStillWork() {
        PacketLog log = new PacketLog(10);
        log.setRecording(true);
        log.add(PacketLog.Direction.IN, "A", "block=minecraft:stone", 1);
        assertEquals(1, log.snapshot("minecraft:stone", true, true, false).size());
        assertEquals(0, log.snapshot("minecraft:dirt", true, true, false).size());
    }

    @Test
    void gapsBetweenPackets() {
        PacketLog log = sample();
        long thirdId = log.capture().get(2).entry().id();
        assertEquals(1000, log.gapBefore(thirdId));
        assertEquals(1500, log.gapBeforeSameType(thirdId));
        assertEquals(-1, log.gapBeforeSameType(log.capture().get(0).entry().id()));
    }

    @Test
    void rulesMatchNameSideAndText() {
        PacketRules rules = new PacketRules();
        rules.add(PacketRules.Action.DROP, PacketRules.Side.OUT, "carrieditem", "slot=5");
        assertNull(rules.match(PacketLog.Direction.IN, "ServerboundSetCarriedItemPacket", () -> "slot=5"));
        assertNull(rules.match(PacketLog.Direction.OUT, "ServerboundSetCarriedItemPacket", () -> "slot=4"));
        PacketRules.Rule hit = rules.match(PacketLog.Direction.OUT, "ServerboundSetCarriedItemPacket", () -> "slot=5");
        assertNotNull(hit);
        assertEquals(1, hit.hits);
    }

    @Test
    void rulesDoNotReadTextWithoutAFilter() {
        PacketRules rules = new PacketRules();
        rules.add(PacketRules.Action.BREAK, PacketRules.Side.BOTH, "Move", "");
        assertNotNull(rules.match(PacketLog.Direction.IN, "ClientboundMoveEntityPacket", () -> {
            throw new AssertionError("details were read");
        }));
    }

    @Test
    void rulesSurviveSavingAndBrokenFilesAreIgnored(@TempDir Path dir) throws IOException {
        PacketRules rules = new PacketRules();
        rules.add(PacketRules.Action.BREAK, PacketRules.Side.IN, "Chat", "hello");
        rules.save(dir.resolve("rules.json"));
        PacketRules loaded = new PacketRules();
        loaded.load(dir.resolve("rules.json"));
        assertEquals("BREAK in Chat [hello]", loaded.all().getFirst().describe());
        java.nio.file.Files.writeString(dir.resolve("bad.json"), "{nope");
        loaded.load(dir.resolve("bad.json"));
        assertTrue(loaded.isEmpty());
    }

    @Test
    void captureRoundTripKeepsFieldsPhaseAndSize(@TempDir Path dir) throws IOException {
        Path file = dir.resolve("a" + PacketCapture.EXTENSION);
        PacketCapture.write(sample(), file);
        PacketLog loaded = PacketCapture.read(file);
        List<PacketLog.Captured> all = loaded.capture();
        assertEquals(3, all.size());
        assertEquals("configuration", all.get(1).entry().phase());
        assertEquals(2, all.get(1).entry().fields().size());
        assertEquals(12, all.get(0).bytes());
        assertEquals(List.of(file.getFileName().toString()), PacketCapture.list(dir));
    }

    @Test
    void readingAnotherFileFailsCleanly(@TempDir Path dir) throws IOException {
        java.nio.file.Files.writeString(dir.resolve("x" + PacketCapture.EXTENSION), "[1,2]");
        try {
            PacketCapture.read(dir.resolve("x" + PacketCapture.EXTENSION));
        } catch (IOException expected) {
            return;
        }
        throw new AssertionError("expected an IOException");
    }
}
