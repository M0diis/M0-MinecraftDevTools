package me.m0dii.modules.packets;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PacketEditTest {
    enum Mode { A, B }

    record Sample(int slot, String name, boolean flag, Mode mode, java.util.List<String> extra) {
        Sample {
            if (slot < 0) {
                throw new IllegalArgumentException("slot must not be negative");
            }
        }
    }

    private final Sample sample = new Sample(3, "x", false, Mode.A, List.of("keep"));

    @Test
    void listsOnlySimpleComponents() {
        assertEquals(List.of("slot", "name", "flag", "mode"), PacketEdit.editable(sample));
    }

    @Test
    void changesOneValueAndKeepsTheRest() {
        Sample edited = (Sample) PacketEdit.with(sample, "slot", "7");
        assertEquals(7, edited.slot());
        assertEquals("x", edited.name());
        assertEquals(List.of("keep"), edited.extra());
        assertEquals(Mode.B, ((Sample) PacketEdit.with(sample, "mode", "b")).mode());
        assertEquals(3, sample.slot());
    }

    @Test
    void explainsBadInput() {
        assertThrows(IllegalArgumentException.class, () -> PacketEdit.with(sample, "slot", "abc"));
        assertThrows(IllegalArgumentException.class, () -> PacketEdit.with(sample, "flag", "maybe"));
        assertThrows(IllegalArgumentException.class, () -> PacketEdit.with(sample, "mode", "C"));
        assertThrows(IllegalArgumentException.class, () -> PacketEdit.with(sample, "extra", "x"));
        IllegalArgumentException rejected = assertThrows(IllegalArgumentException.class,
                () -> PacketEdit.with(sample, "slot", "-1"));
        assertEquals("Rejected: slot must not be negative", rejected.getMessage());
    }

    @Test
    void plainClassesCannotBeEdited() {
        assertEquals(List.of(), PacketEdit.editable("not a record"));
        assertThrows(IllegalArgumentException.class, () -> PacketEdit.with("text", "x", "1"));
    }
}
