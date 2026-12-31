package com.regstar.obsidiannotification.core.tasks;

import java.time.DayOfWeek;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps a small Obsidian Tasks {@code 🔁} English phrase subset onto {@link RepeatRule},
 * or marks the recurrence as unsupported for silent approximation.
 */
final class ObsidianTasksRecurrenceMapper {
    private static final Pattern EVERY_N_DAYS =
            Pattern.compile("(?i)^every\\s+(\\d+)\\s+days?$");
    private static final Pattern EVERY_N_WEEKS =
            Pattern.compile("(?i)^every\\s+(\\d+)\\s+weeks?$");
    private static final Pattern EVERY_DAY_WHEN_DONE =
            Pattern.compile("(?i)^every\\s+day\\s+when\\s+done$");
    private static final Pattern EVERY_WEEK_WHEN_DONE =
            Pattern.compile("(?i)^every\\s+week\\s+when\\s+done$");
    private static final Pattern EVERY_WEEK_ON =
            Pattern.compile("(?i)^every (?:(\\d+) )?weeks? on (.+)$");
    private static final Pattern MONTHLY =
            Pattern.compile("(?i)^every (?:(\\d+) )?months?(?: on (?:the )?(last day|\\d{1,2}(?:st|nd|rd|th)?))?$");

    private ObsidianTasksRecurrenceMapper() {
    }

    static RepeatRule mapOrNull(String raw, boolean[] unsupportedFlag) {
        if (raw == null) {
            return null;
        }
        String value = raw.trim();
        if (value.isEmpty()) {
            return null;
        }
        String compact = value.replaceAll("\\s+", " ").trim();

        if (unsupportedFlag != null && unsupportedFlag.length > 0) {
            unsupportedFlag[0] = false;
        }

        if (compact.equalsIgnoreCase("every day")) {
            return RepeatRule.interval(1, RepeatRule.Unit.DAYS);
        }
        if (compact.equalsIgnoreCase("every week")) {
            return RepeatRule.interval(1, RepeatRule.Unit.WEEKS);
        }
        if (compact.equalsIgnoreCase("every month")) {
            return RepeatRule.interval(1, RepeatRule.Unit.MONTHS);
        }
        if (compact.equalsIgnoreCase("every year")) {
            markUnsupported(unsupportedFlag);
            return null;
        }
        if (compact.equalsIgnoreCase("every weekday")) {
            return RepeatRule.weekly(1, weekdays());
        }

        Matcher mDays = EVERY_N_DAYS.matcher(compact);
        if (mDays.find()) {
            int n = parsePositiveInt(mDays.group(1));
            return n > 0 ? RepeatRule.interval(n, RepeatRule.Unit.DAYS) : null;
        }

        Matcher mWeeks = EVERY_N_WEEKS.matcher(compact);
        if (mWeeks.find()) {
            int n = parsePositiveInt(mWeeks.group(1));
            return n > 0 ? RepeatRule.interval(n, RepeatRule.Unit.WEEKS) : null;
        }

        if (EVERY_DAY_WHEN_DONE.matcher(compact).matches()) {
            markUnsupported(unsupportedFlag);
            return null;
        }
        if (EVERY_WEEK_WHEN_DONE.matcher(compact).matches()) {
            markUnsupported(unsupportedFlag);
            return null;
        }

        Matcher weekOn = EVERY_WEEK_ON.matcher(compact);
        if (weekOn.matches()) {
            int weeks = weekOn.group(1) == null ? 1 : parsePositiveInt(weekOn.group(1));
            EnumSet<DayOfWeek> days = EnumSet.noneOf(DayOfWeek.class);
            for (String part : weekOn.group(2).split("(?i) *, *(?:and )?| and ", -1)) {
                DayOfWeek day = parseDayName(part);
                if (day == null) {
                    markUnsupported(unsupportedFlag);
                    return null;
                }
                days.add(day);
            }
            if (weeks > 0) return RepeatRule.weekly(weeks, days);
        }

        Matcher monthly = MONTHLY.matcher(compact);
        if (monthly.matches()) {
            int months = monthly.group(1) == null ? 1 : parsePositiveInt(monthly.group(1));
            String selector = monthly.group(2);
            if (months > 0) {
                if (selector == null) return RepeatRule.interval(months, RepeatRule.Unit.MONTHS);
                if (selector.equalsIgnoreCase("last day")) return RepeatRule.monthlyLastDay(months);
                int day = parsePositiveInt(selector.replaceAll("[a-zA-Z]", ""));
                if (day >= 1 && day <= 31) return RepeatRule.monthly(months, day);
            }
        }

        markUnsupported(unsupportedFlag);
        return null;
    }

    static boolean isWhenDonePhrase(String raw) {
        if (raw == null) {
            return false;
        }
        String compact = raw.trim().replaceAll("\\s+", " ");
        return EVERY_DAY_WHEN_DONE.matcher(compact).matches()
                || EVERY_WEEK_WHEN_DONE.matcher(compact).matches();
    }

    private static void markUnsupported(boolean[] unsupportedFlag) {
        if (unsupportedFlag != null && unsupportedFlag.length > 0) {
            unsupportedFlag[0] = true;
        }
    }

    private static int parsePositiveInt(String raw) {
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static Set<DayOfWeek> weekdays() {
        return EnumSet.of(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY
        );
    }

    private static DayOfWeek parseDayName(String raw) {
        String name = raw.trim().toUpperCase(Locale.ROOT);
        for (DayOfWeek day : DayOfWeek.values()) {
            if (day.name().equals(name) || day.name().substring(0, 3).equals(name)) return day;
        }
        return null;
    }
}
