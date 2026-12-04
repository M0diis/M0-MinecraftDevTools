package me.m0dii.modules.automation;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;

/**
 * Cron-style schedule on the real-world clock: {@code minute hour day-of-month month day-of-week}, or six fields with
 * leading {@code second}. Each field takes {@code *}, a number, {@code a-b}, a list {@code a,b,c} and steps
 * ({@code *}{@code /5}, {@code 10-30/5}). Months and weekdays may be named (jan, mon). Weekday 0 or 7 is Sunday.
 * A five-field schedule fires at second 0. When both day fields are restricted either may match, as in cron.
 */
public final class AutomationCron {
    private static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};
    private static final String[] DAYS = {"sun", "mon", "tue", "wed", "thu", "fri", "sat"};

    private final BitSet seconds;
    private final BitSet minutes;
    private final BitSet hours;
    private final BitSet days;
    private final BitSet months;
    private final BitSet weekdays;
    private final boolean daysAny;
    private final boolean weekdaysAny;

    private AutomationCron(BitSet seconds, BitSet minutes, BitSet hours, BitSet days, BitSet months, BitSet weekdays,
                           boolean daysAny, boolean weekdaysAny) {
        this.seconds = seconds;
        this.minutes = minutes;
        this.hours = hours;
        this.days = days;
        this.months = months;
        this.weekdays = weekdays;
        this.daysAny = daysAny;
        this.weekdaysAny = weekdaysAny;
    }

    /** Returns a description of what is wrong with {@code expression}, or null when it is a valid schedule. */
    public static @Nullable String validate(@Nullable String expression) {
        try {
            parse(expression);
            return null;
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    public static @NotNull AutomationCron parse(@Nullable String expression) {
        String text = expression == null ? "" : expression.trim();
        if (text.isEmpty()) {
            throw new IllegalArgumentException("Empty schedule.");
        }
        String[] f = text.split("\\s+");
        if (f.length != 5 && f.length != 6) {
            throw new IllegalArgumentException("Expected 5 fields (min hour day month weekday) or 6 with seconds, got " + f.length + ".");
        }
        int o = f.length == 6 ? 1 : 0;
        BitSet sec = f.length == 6 ? field(f[0], 0, 59, "second", null) : single(0);
        BitSet dow = field(f[o + 4], 0, 7, "weekday", DAYS);
        if (dow.get(7)) {
            dow.set(0);
        }
        return new AutomationCron(sec, field(f[o], 0, 59, "minute", null), field(f[o + 1], 0, 23, "hour", null),
                field(f[o + 2], 1, 31, "day", null), field(f[o + 3], 1, 12, "month", MONTHS), dow,
                f[o + 2].equals("*"), f[o + 4].equals("*"));
    }

    private static BitSet single(int value) {
        BitSet set = new BitSet();
        set.set(value);
        return set;
    }

    private static BitSet field(String text, int min, int max, String name, @Nullable String[] names) {
        BitSet set = new BitSet();
        for (String part : text.split(",")) {
            if (part.isEmpty()) {
                throw new IllegalArgumentException("Empty entry in " + name + " field.");
            }
            int step = 1;
            String range = part;
            int slash = part.indexOf('/');
            if (slash >= 0) {
                step = number(part.substring(slash + 1), name, null, 1);
                range = part.substring(0, slash);
                if (step < 1) {
                    throw new IllegalArgumentException("Step in " + name + " must be at least 1.");
                }
            }
            int lo;
            int hi;
            if (range.equals("*")) {
                lo = min;
                hi = max;
                if (names == DAYS) {
                    hi = 6;
                }
            } else if (range.contains("-")) {
                String[] ends = range.split("-", 2);
                lo = number(ends[0], name, names, min);
                hi = number(ends[1], name, names, min);
            } else {
                lo = number(range, name, names, min);
                hi = slash >= 0 ? max : lo;
            }
            if (lo < min || hi > max || lo > hi) {
                throw new IllegalArgumentException("'" + part + "' is outside " + min + "-" + max + " for " + name + ".");
            }
            for (int v = lo; v <= hi; v += step) {
                set.set(v);
            }
        }
        return set;
    }

    private static int number(String text, String name, @Nullable String[] names, int base) {
        String t = text.toLowerCase(Locale.ROOT);
        if (names != null) {
            for (int i = 0; i < names.length; i++) {
                if (names[i].equals(t)) {
                    return names == MONTHS ? i + 1 : i;
                }
            }
        }
        try {
            return Integer.parseInt(t);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("'" + text + "' is not a valid " + name + ".");
        }
    }

    public boolean matches(@NotNull ZonedDateTime t) {
        if (!seconds.get(t.getSecond()) || !minutes.get(t.getMinute()) || !hours.get(t.getHour()) || !months.get(t.getMonthValue())) {
            return false;
        }
        boolean dayOk = days.get(t.getDayOfMonth());
        boolean weekdayOk = weekdays.get(t.getDayOfWeek().getValue() % 7);
        if (daysAny && weekdaysAny) {
            return true;
        }
        if (daysAny) {
            return weekdayOk;
        }
        if (weekdaysAny) {
            return dayOk;
        }
        return dayOk || weekdayOk;
    }

    public boolean matches(long epochMs, @NotNull ZoneId zone) {
        return matches(Instant.ofEpochMilli(epochMs).atZone(zone));
    }

    /** The next {@code count} firing times after {@code from}, searching up to a year ahead. */
    public @NotNull List<ZonedDateTime> next(@NotNull ZonedDateTime from, int count) {
        List<ZonedDateTime> out = new ArrayList<>();
        ZonedDateTime t = from.withNano(0).plusSeconds(1);
        // Whole minutes are enough unless the seconds field is restricted.
        boolean everySecond = seconds.cardinality() > 1 || !seconds.get(0);
        ZonedDateTime limit = from.plusYears(1);
        if (!everySecond) {
            t = t.withSecond(0);
            if (!t.isAfter(from)) {
                t = t.plusMinutes(1);
            }
        }
        int guard = 0;
        while (out.size() < count && t.isBefore(limit) && guard++ < 600_000) {
            if (matches(t)) {
                out.add(t);
            }
            t = everySecond ? t.plusSeconds(1) : t.plusMinutes(1);
            if (everySecond && !hours.get(t.getHour())) {
                // jump to the next hour boundary to keep the scan short
                t = t.withMinute(0).withSecond(0).plusHours(1);
            }
        }
        return out;
    }
}
