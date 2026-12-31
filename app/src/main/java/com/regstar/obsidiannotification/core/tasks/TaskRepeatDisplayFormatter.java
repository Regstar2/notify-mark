package com.regstar.obsidiannotification.core.tasks;

import java.time.DayOfWeek;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Localized strings for repeat information: compact lines for task cards and
 * longer text for editor/details when needed.
 */
public final class TaskRepeatDisplayFormatter {
    private static final String SEP = " \u00b7 ";

    private static String label(String ru, String en) {
        return "en".equals(java.util.Locale.getDefault().getLanguage()) ? en : ru;
    }

    private TaskRepeatDisplayFormatter() {
    }

    /**
     * Single line for task cards: short repeat summary and compact {@code @repeatUntilDone} text,
     * without a leading {@code 🔁} (the card row already shows {@link com.regstar.obsidiannotification.R.drawable#ic_repeat}).
     */
    public static String formatShortCardLine(ObsidianTask task) {
        if (task == null) {
            return "";
        }
        String core = formatShortRepeatCore(task);
        String rud = formatShortRepeatUntilDone(task);
        if (core.isEmpty() && rud.isEmpty()) {
            core = formatShortRepeatCoreFromLegacyInterval(task);
        }
        if (!core.isEmpty() && !rud.isEmpty()) {
            return core + SEP + rud;
        }
        if (!core.isEmpty()) {
            return core;
        }
        return rud;
    }

    /**
     * Primary repeat schedule only (no {@code @repeatUntilDone}), short form for cards.
     */
    public static String formatShortRepeatCore(ObsidianTask task) {
        if (task == null) {
            return "";
        }
        if (task.getRepeatRule() != null) {
            return formatShortMappedRule(task.getRepeatRule());
        }
        String raw = task.getLineMetadata().getRecurrenceRawText().trim();
        if (raw.isEmpty()) {
            return "";
        }
        if (task.getLineMetadata().isRecurrenceWhenDone()) {
            return label("после выполнения не поддержан", "after completion unsupported");
        }
        if (task.getLineMetadata().isRecurrenceUnsupported()) {
            return label("повтор не поддержан", "unsupported repeat");
        }
        return raw;
    }

    /**
     * Full primary repeat line for editor/details/debug: mapped rules in long Russian, or
     * warning prefix plus raw Obsidian recurrence text.
     */
    public static String formatFullPrimaryRepeat(ObsidianTask task) {
        if (task == null) {
            return "";
        }
        if (task.getRepeatRule() != null) {
            return formatFullMappedRule(task.getRepeatRule());
        }
        String raw = task.getLineMetadata().getRecurrenceRawText().trim();
        if (raw.isEmpty()) {
            return "";
        }
        if (task.getLineMetadata().isRecurrenceWhenDone()) {
            return label("\u26A0 повтор после выполнения не поддерживается: ", "⚠ repeat after completion unsupported: ") + raw;
        }
        if (task.getLineMetadata().isRecurrenceUnsupported()) {
            return label("\u26A0 повтор не используется: ", "⚠ repeat ignored: ") + raw;
        }
        return raw;
    }

    /**
     * Same as {@link #formatFullPrimaryRepeat(ObsidianTask)} — kept for existing call sites and tests
     * that expect the detailed primary repeat string.
     */
    public static String formatPrimaryRepeat(ObsidianTask task) {
        return formatFullPrimaryRepeat(task);
    }

    private static String formatShortRepeatUntilDone(ObsidianTask task) {
        Duration d = task.getResolvedRepeatUntilDoneInterval();
        if (d == null) {
            d = task.getExplicitRepeatUntilDoneInterval();
        }
        return formatShortUntilDonePhrase(d);
    }

    private static String formatShortRepeatCoreFromLegacyInterval(ObsidianTask task) {
        if (task.getRepeatMode() == RepeatMode.UNTIL_DONE) {
            return "";
        }
        Duration interval = task.getRepeatInterval();
        if (interval == null || interval.isZero() || interval.isNegative()) {
            return "";
        }
        if (task.getRepeatRule() != null) {
            return "";
        }
        RepeatRule fromDuration = RepeatRule.fromDuration(interval);
        if (fromDuration == null) {
            return "";
        }
        return formatShortMappedRule(fromDuration);
    }

    static String formatShortUntilDonePhrase(Duration duration) {
        if (duration == null || duration.isZero() || duration.isNegative()) {
            return "";
        }
        long totalMin = duration.toMinutes();
        if (totalMin <= 0) {
            totalMin = Math.max(1L, duration.getSeconds() / 60L);
        }
        if (totalMin < 60L) {
            return label("до выполнения ", "until done ") + totalMin + label(" мин.", " min");
        }
        if (totalMin % 60L == 0L) {
            long h = totalMin / 60L;
            if (h == 1L) {
                return label("до выполнения 1 ч", "until done 1 h");
            }
            return label("до выполнения ", "until done ") + h + label(" ч", " h");
        }
        return label("до выполнения ", "until done ") + totalMin + label(" мин.", " min");
    }

    static String formatShortMappedRule(RepeatRule rule) {
        if (rule == null) {
            return "";
        }
        RepeatRule.Unit unit = rule.getUnit();
        int n = rule.getAmount();
        if (unit == RepeatRule.Unit.MINUTES) {
            if (n == 1) {
                return label("каждую минуту", "every minute");
            }
            return label("каждые ", "every ") + n + label(" мин.", " min");
        }
        if (unit == RepeatRule.Unit.HOURS) {
            if (n == 1) {
                return label("каждый час", "hourly");
            }
            return label("каждые ", "every ") + n + label(" ч", " h");
        }
        if (unit == RepeatRule.Unit.DAYS) {
            if (n == 1) {
                return label("ежедневно", "daily");
            }
            return label("каждые ", "every ") + n + label(" дн.", " d");
        }
        if (unit == RepeatRule.Unit.WEEKS) {
            return formatShortWeeks(rule);
        }
        if (unit == RepeatRule.Unit.MONTHS) {
            if (n == 1) {
                return label("ежемесячно", "monthly");
            }
            return label("каждые ", "every ") + n + label(" мес.", " mo");
        }
        return rule.formatForUi();
    }

    private static String formatShortWeeks(RepeatRule rule) {
        int n = rule.getAmount();
        if (!rule.hasDaySelector()) {
            if (n == 1) {
                return label("еженедельно", "weekly");
            }
            return label("каждые ", "every ") + n + label(" нед.", " wk");
        }
        Set<DayOfWeek> days = rule.getDaysOfWeek();
        String weeklyCore = n == 1
                ? label("еженедельно", "weekly")
                : (label("каждые ", "every ") + n + label(" нед.", " wk"));
        if (days.equals(weekdays())) {
            if (n == 1) {
                return label("по будням", "weekdays");
            }
            return weeklyCore + SEP + label("по будням", "weekdays");
        }
        if (days.equals(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
            if (n == 1) {
                return label("по выходным", "weekends");
            }
            return weeklyCore + SEP + label("по выходным", "weekends");
        }
        if (days.size() == 1) {
            return weeklyCore + SEP + dayShortAbbr(days.iterator().next());
        }
        if (days.size() >= 2 && days.size() <= 3) {
            return weeklyCore + SEP + joinDayShortAbbrs(days);
        }
        return weeklyCore + SEP + label("выбранные дни", "selected days");
    }

    private static String joinDayShortAbbrs(Set<DayOfWeek> days) {
        List<DayOfWeek> ordered = new ArrayList<>(days);
        ordered.sort(Comparator.comparingInt(DayOfWeek::getValue));
        StringBuilder sb = new StringBuilder();
        for (DayOfWeek d : ordered) {
            if (sb.length() > 0) {
                sb.append(", ");
            }
            sb.append(dayShortAbbr(d));
        }
        return sb.toString();
    }

    private static String dayShortAbbr(DayOfWeek d) {
        switch (d) {
            case MONDAY:
                return label("пн", "Mo");
            case TUESDAY:
                return label("вт", "Tu");
            case WEDNESDAY:
                return label("ср", "We");
            case THURSDAY:
                return label("чт", "Th");
            case FRIDAY:
                return label("пт", "Fr");
            case SATURDAY:
                return label("сб", "Sa");
            case SUNDAY:
            default:
                return label("вс", "Su");
        }
    }

    private static String formatFullMappedRule(RepeatRule rule) {
        if (rule == null) {
            return "";
        }
        RepeatRule.Unit unit = rule.getUnit();
        int n = rule.getAmount();
        if (unit == RepeatRule.Unit.MINUTES || unit == RepeatRule.Unit.HOURS) {
            return rule.formatForUi();
        }
        if (unit == RepeatRule.Unit.DAYS) {
            if (n == 1) {
                return label("каждый день", "every day");
            }
            return label("каждые ", "every ") + n + label(" дня", " days");
        }
        if (unit == RepeatRule.Unit.WEEKS) {
            if (rule.hasDaySelector()) {
                Set<DayOfWeek> days = rule.getDaysOfWeek();
                if (days.equals(weekdays())) {
                    return label("по будням", "weekdays");
                }
                if (days.equals(EnumSet.of(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY))) {
                    return label("по выходным", "weekends");
                }
                if (rule.getAmount() == 1 && days.size() == 1) {
                    return weekdayPhraseFull(days.iterator().next());
                }
                return label("каждые ", "every ") + rule.getAmount()
                        + label(" нед. (несколько дней)", " wk (multiple days)");
            }
            if (n == 1) {
                return label("каждую неделю", "every week");
            }
            return label("каждые ", "every ") + n + label(" недели", " weeks");
        }
        if (unit == RepeatRule.Unit.MONTHS) {
            if (rule.hasMonthDaySelector()) {
                return label("каждые ", "every ") + n + label(" мес. (день месяца)", " mo (day of month)");
            }
            if (n == 1) {
                return label("каждый месяц", "every month");
            }
            return label("каждые ", "every ") + n + label(" месяца", " months");
        }
        return rule.formatForUi();
    }

    private static EnumSet<DayOfWeek> weekdays() {
        return EnumSet.of(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY
        );
    }

    private static String weekdayPhraseFull(DayOfWeek d) {
        switch (d) {
            case MONDAY:
                return label("каждый понедельник", "every Monday");
            case TUESDAY:
                return label("каждый вторник", "every Tuesday");
            case WEDNESDAY:
                return label("каждую среду", "every Wednesday");
            case THURSDAY:
                return label("каждый четверг", "every Thursday");
            case FRIDAY:
                return label("каждую пятницу", "every Friday");
            case SATURDAY:
                return label("каждую субботу", "every Saturday");
            case SUNDAY:
            default:
                return label("каждое воскресенье", "every Sunday");
        }
    }
}
