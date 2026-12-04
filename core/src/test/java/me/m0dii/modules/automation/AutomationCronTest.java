package me.m0dii.modules.automation;

import org.junit.jupiter.api.Test;

import java.time.ZoneId;
import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.*;

class AutomationCronTest {
    private static final ZoneId ZONE = ZoneId.of("UTC");

    private static ZonedDateTime at(int y, int mo, int d, int h, int mi, int s) {
        return ZonedDateTime.of(y, mo, d, h, mi, s, 0, ZONE);
    }

    @Test
    void dailyScheduleFiresOnlyAtItsMinute() {
        AutomationCron cron = AutomationCron.parse("30 8 * * *");
        assertTrue(cron.matches(at(2026, 12, 7, 8, 30, 0)));
        assertFalse(cron.matches(at(2026, 12, 7, 8, 31, 0)));
        assertFalse(cron.matches(at(2026, 12, 7, 8, 30, 1)), "five fields fire at second 0 only");
    }

    @Test
    void stepsRangesAndNames() {
        assertTrue(AutomationCron.parse("*/5 * * * *").matches(at(2026, 12, 7, 3, 15, 0)));
        assertFalse(AutomationCron.parse("*/5 * * * *").matches(at(2026, 12, 7, 3, 16, 0)));
        AutomationCron weekdays = AutomationCron.parse("0 12 * * mon-fri");
        assertTrue(weekdays.matches(at(2026, 12, 7, 12, 0, 0)));   // Monday
        assertFalse(weekdays.matches(at(2026, 12, 6, 12, 0, 0)));  // Sunday
        assertTrue(AutomationCron.parse("*/30 * * * * *").matches(at(2026, 12, 7, 1, 1, 30)));
    }

    @Test
    void reportsInvalidSchedulesAndFindsNextRuns() {
        assertNotNull(AutomationCron.validate("61 * * * *"));
        assertNotNull(AutomationCron.validate("* * *"));
        assertNull(AutomationCron.validate("0 0 1 jan *"));
        assertEquals(at(2026, 12, 7, 8, 30, 0), AutomationCron.parse("30 8 * * *").next(at(2026, 12, 7, 8, 0, 0), 1).getFirst());
        assertEquals(at(2026, 12, 8, 8, 30, 0), AutomationCron.parse("30 8 * * *").next(at(2026, 12, 7, 8, 30, 0), 1).getFirst());
    }
}
