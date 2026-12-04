package me.m0dii.modules;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModuleBaseTest {
    private static final class Probe extends ModuleBase {
        final List<String> events = new ArrayList<>();
        boolean allowed = true;

        Probe(boolean enabled) {
            super("probe", "Probe", enabled);
        }

        @Override
        protected boolean canEnable() {
            return allowed;
        }

        @Override
        protected void onEnableRefused() {
            events.add("refused");
        }

        @Override
        protected void showStatus(String message) {
            events.add("status:" + message);
        }

        @Override
        protected String keyLabel() {
            return "K";
        }

        @Override
        protected void onToggled() {
            events.add("toggled:" + enabled);
        }

        @Override
        protected void onEnable() {
            events.add("enable");
        }

        @Override
        protected void onDisable() {
            events.add("disable");
        }

        @Override
        protected void onUserEnabled() {
            events.add("user");
        }
    }

    @Test
    void enablingRunsTheHooksInOrder() {
        Probe m = new Probe(false);
        m.setEnabled(true);
        assertTrue(m.isEnabled());
        assertEquals(List.of("enable", "toggled:true"), m.events);
    }

    @Test
    void settingTheSameStateDoesNothing() {
        Probe m = new Probe(true);
        m.setEnabled(true);
        assertTrue(m.events.isEmpty());
    }

    @Test
    void aRefusedEnableStaysOff() {
        Probe m = new Probe(false);
        m.allowed = false;
        m.setEnabled(true);
        assertFalse(m.isEnabled());
        assertEquals(List.of("refused"), m.events);
    }

    @Test
    void togglingAnnouncesTheChangeAndMarksUserEnables() {
        Probe m = new Probe(false);
        m.toggleEnabled();
        assertEquals(List.of("enable", "toggled:true", "user", "status:Probe enabled"), m.events);
        m.events.clear();
        m.toggleEnabled();
        assertEquals(List.of("disable", "toggled:false", "status:Probe disabled"), m.events);
    }

    @Test
    void aRefusedToggleSaysNothing() {
        Probe m = new Probe(false);
        m.allowed = false;
        m.toggleEnabled();
        assertEquals(List.of("refused"), m.events);
    }

    @Test
    void settingsListStartsWithKeyAndToggleAndSelectingTheToggleFlipsIt() {
        Probe m = new Probe(false);
        assertEquals(List.of("Key: K", "Toggle: OFF"), m.getSettingsDisplay());
        m.onSettingSelected(1);
        assertEquals(List.of("Key: K", "Toggle: ON"), m.getSettingsDisplay());
        m.onSettingSelected(0);
        assertTrue(m.isEnabled());
    }
}
