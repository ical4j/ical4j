/**
 * Copyright (c) 2012, Ben Fortuna
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  o Redistributions of source code must retain the above copyright
 * notice, this list of conditions and the following disclaimer.
 *
 *  o Redistributions in binary form must reproduce the above copyright
 * notice, this list of conditions and the following disclaimer in the
 * documentation and/or other materials provided with the distribution.
 *
 *  o Neither the name of Ben Fortuna nor the names of any other contributors
 * may be used to endorse or promote products derived from this software
 * without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.fortuna.ical4j.model;

import net.fortuna.ical4j.transform.recurrence.Frequency;
import net.fortuna.ical4j.util.CompatibilityHints;
import net.fortuna.ical4j.util.TimeZones;
import org.jspecify.annotations.Nullable;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.time.zone.ZoneOffsetTransition;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.LongPredicate;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

/**
 * The recurrence periods of a rule in the calendar of its RSCALE rule part (RFC 7529 section 4), and the days that
 * the BYMONTH, BYWEEKNO, BYYEARDAY, BYMONTHDAY and BYDAY rule parts select in each of them. The rule parts for the
 * time of day, and BYSETPOS, don't depend on the calendar and are applied by {@link Recur#getRScaleCandidates}.
 *
 * <p>SKIP applies to the invalid dates of RFC 7529 section 4.1: a leap month of BYMONTH that the year doesn't have, a
 * day of BYMONTHDAY or of the seed that the month doesn't have, and in a YEARLY rule a day of BYYEARDAY that the year
 * doesn't have. With BYMONTH, BYWEEKNO or BYMONTHDAY, which can't match a day that doesn't exist, that day of the
 * year is omitted. So is a week of BYWEEKNO that the year doesn't have: the RFC lists it too, but not where it would
 * move to.</p>
 *
 * <p>Periods are numbered from zero, the period of the seed, and are INTERVAL apart. The weeks of BYWEEKNO belong to
 * week-based years, so with it the period of the seed is its week-based year. The period before the seed's, number
 * -1, can have dates on or after the seed (see {@link #getFirstPeriod()}).</p>
 *
 * <p>The days of a DAILY, WEEKLY, MONTHLY or YEARLY rule are worked out without the time zone of the seed, which can
 * move the time of day of the seed on some of them: the zone is only applied to complete local times (see
 * {@link #atZone}). The periods of a rule with a shorter frequency are elapsed time, so those are dates in the
 * zone.</p>
 *
 * @param <T> the temporal type of the seed
 */
final class RScalePeriods<T extends Temporal> {

    /**
     * The most days (or hours of a day) to look at for the next one that the rule doesn't exclude.
     */
    private static final int MAX_EXCLUDED = 1_000;

    private final Recur<T> recur;

    private final RScaleCalendar calendar;

    private final Frequency frequency;

    private final Recur.Skip skip;

    /**
     * The months of BYMONTH. A leap month, which these calendars don't have, is moved to the month before or after
     * by SKIP, so this may include the month after the last.
     */
    private final Set<Integer> months;

    private final Set<Integer> weekNos;

    private final Set<Integer> yearDays;

    private final Set<Integer> monthDays;

    /**
     * The offsets of each day of BYDAY, zero for a day without one. A day is looked up here for every day of a search,
     * and the number of offsets isn't limited.
     */
    private final Map<DayOfWeek, Set<Integer>> weekDays;

    private final Set<Integer> hours;
    private final Set<Integer> minutes;

    private final DayOfWeek weekStart;

    RScalePeriods(Recur<T> recur, RScaleCalendar calendar) {
        this.recur = recur;
        this.calendar = calendar;
        this.frequency = recur.getFrequency();
        this.skip = recur.getSkip() != null ? recur.getSkip() : Recur.Skip.OMIT;
        this.months = new TreeSet<>();
        for (Month month : recur.getMonthList()) {
            if (!month.isLeapMonth() || skip == Recur.Skip.BACKWARD) {
                months.add(month.getMonthOfYear());
            } else if (skip == Recur.Skip.FORWARD) {
                months.add(month.getMonthOfYear() + 1);
            }
        }
        this.weekNos = new HashSet<>(recur.getWeekNoList());
        this.yearDays = new HashSet<>(recur.getYearDayList());
        this.monthDays = new HashSet<>(recur.getMonthDayList());
        this.weekDays = new EnumMap<>(DayOfWeek.class);
        for (WeekDay weekDay : recur.getDayList()) {
            final DayOfWeek dayOfWeek = WeekDay.getDayOfWeek(weekDay);
            if (dayOfWeek != null) {
                weekDays.computeIfAbsent(dayOfWeek, day -> new HashSet<>()).add(weekDay.getOffset());
            }
        }
        this.hours = new HashSet<>(recur.getHourList());
        // BYMINUTE also limits a MINUTELY rule, but never excludes more than 59 periods of it
        this.minutes = frequency == Frequency.SECONDLY ? new HashSet<>(recur.getMinuteList()) : Set.of();
        // RFC5545 3.3.10: the default value of WKST is MO
        final DayOfWeek wkst = WeekDay.getDayOfWeek(recur.getWeekStartDay());
        this.weekStart = wkst != null ? wkst : DayOfWeek.MONDAY;
    }

    /**
     * The date representing a period, to compare it with other dates: the start of its first day in a DAILY, WEEKLY,
     * MONTHLY or YEARLY rule, and otherwise the seed plus the intervals before it. The start of a day that the zone
     * skips is that of the next day. No later period has a date before it.
     *
     * @param seed  the start date of the first instance of the recurrence
     * @param index the number of the period
     * @return the date representing the period, or null if it is past the years that rules are calculated in
     */
    @Nullable T getPeriod(T seed, long index) {
        if (hasDays(seed)) {
            final OptionalLong day = getFirstDay(seed, index);
            return day.isPresent() ? atStartOfDay(seed, day.getAsLong()) : null;
        }
        final T period;
        try {
            period = recur.increment(seed, index);
        } catch (DateTimeException | ArithmeticException e) {
            // past the range of the temporal type..
            return null;
        }
        return !period.isSupported(ChronoField.EPOCH_DAY) || RScaleCalendar.isDayInRange(epochDay(period))
                ? period : null;
    }

    /**
     * Whether periods are days or longer. A DAILY rule doesn't need the days if it has no parts that limit them, so it
     * also supports a seed without a local date (such as an Instant).
     */
    private boolean hasDays(T seed) {
        return frequency == Frequency.WEEKLY || frequency == Frequency.MONTHLY || frequency == Frequency.YEARLY
                || (frequency == Frequency.DAILY && seed.isSupported(ChronoField.EPOCH_DAY));
    }

    /**
     * The first day of a period of a DAILY, WEEKLY, MONTHLY or YEARLY rule, or none if it is past the years that rules
     * are calculated in.
     */
    private OptionalLong getFirstDay(T seed, long index) {
        final long seedDay = epochDay(seed);
        if (!RScaleCalendar.isDayInRange(seedDay)) {
            return OptionalLong.empty();
        }
        final long step = index * Math.max(recur.getInterval(), 1);
        if (frequency == Frequency.DAILY || frequency == Frequency.WEEKLY) {
            final long day = frequency == Frequency.DAILY ? seedDay + step : startOfWeek(seedDay) + 7 * step;
            return RScaleCalendar.isDayInRange(day) ? OptionalLong.of(day) : OptionalLong.empty();
        }
        final RScaleCalendar.Date seedDate = calendar.dateOf(seedDay);
        final int monthsInYear = calendar.getMonthsInYear();
        final long year;
        int month = 1;
        if (frequency == Frequency.YEARLY) {
            year = (weekNos.isEmpty() ? seedDate.year : weekBasedYear(seedDate.year, seedDay)) + step;
        } else {
            final long months = seedDate.year * monthsInYear + seedDate.month - 1 + step;
            year = Math.floorDiv(months, (long) monthsInYear);
            month = Math.floorMod(months, monthsInYear) + 1;
        }
        return RScaleCalendar.isYearInRange(year) ? OptionalLong.of(calendar.monthStart(year, month))
                : OptionalLong.empty();
    }

    /**
     * The first period that can have dates on or after the seed. That is the period before the seed's if the two are
     * adjacent, as SKIP=FORWARD moves the last days of a month to the first day of the next.
     *
     * <p>With INTERVAL above 1 the period before is further away. A seed that SKIP moved into its month then isn't an
     * occurrence, as the intervals count from the month or year that DTSTART is in (RFC 7529 section 3), and the rule
     * doesn't say that the seed was moved. A week is different: every day is in exactly one week-based year, so with
     * BYWEEKNO that year is the period of the seed, even if it is not the calendar year of the seed.</p>
     *
     * @return the number of a period, -1 or 0
     */
    long getFirstPeriod() {
        return isAdjacent() ? -1 : 0;
    }

    /**
     * Finds the period to start a search from.
     *
     * @param seed the start date of the first instance of the recurrence
     * @param from the start of the search
     * @return the number of a period, before which no period has dates on or after the specified date
     */
    long getFirstPeriod(T seed, Temporal from) {
        // the time from the start of a period to the last date it can have, or more: a month and a year can both
        // reach the first day of the next one, and a year with a leap month after its last month a month further..
        final Duration reach;
        switch (frequency) {
            case YEARLY: reach = Duration.ofDays(400); break;
            case MONTHLY: reach = Duration.ofDays(33); break;
            case WEEKLY: reach = Duration.ofDays(8); break;
            case DAILY: reach = Duration.ofDays(2); break;
            default: reach = Duration.of(1, recur.getCalIncField());
        }
        // a date is compared as the start of its day..
        final Temporal start = from instanceof LocalDate ? ((LocalDate) from).atStartOfDay() : from;
        return firstNotBefore(seed, getFirstPeriod(), start.minus(reach));
    }

    /**
     * Finds the period to continue from after a period without dates. The parts of a WEEKLY rule or one with a
     * shorter period can exclude more periods in a row than are searched one at a time
     * ({@link Recur#KEY_MAX_INCREMENT_COUNT}), such as the days of a DAILY rule that aren't in its months.
     *
     * @param seed   the start date of the first instance of the recurrence
     * @param period the date representing the period
     * @param index  the number of the period
     * @return the number of a later period, before which no period has dates
     */
    long getNextPeriod(T seed, T period, long index) {
        if (frequency == Frequency.MONTHLY || frequency == Frequency.YEARLY
                || !period.isSupported(ChronoField.EPOCH_DAY)) {
            return index + 1;
        }
        if (hasDays(seed)) {
            return getNextPeriod(epochDay(seed), index);
        }
        final long day = epochDay(period);
        if (isIncludedDay(day)) {
            if (isIncludedHour(period)) {
                return isIncludedMinute(period) ? index + 1 : firstNotBefore(seed, index + 1, nextIncludedMinute(period));
            }
            Temporal hour = period;
            for (int i = 0; i < MAX_EXCLUDED && !(isIncludedDay(epochDay(hour)) && isIncludedHour(hour)); i++) {
                hour = nextHour(hour);
            }
            return firstNotBefore(seed, index + 1, hour);
        }
        return firstNotBefore(seed, index + 1, startOfDay(period, nextIncludedDay(day + 1)));
    }

    /**
     * The first period of a DAILY or WEEKLY rule after the specified one that has an included day, or is an interval
     * after such a period.
     */
    private long getNextPeriod(long seedDay, long index) {
        final int days = frequency == Frequency.WEEKLY ? 7 : 1;
        final long first = frequency == Frequency.WEEKLY ? startOfWeek(seedDay) : seedDay;
        final long length = (long) days * Math.max(recur.getInterval(), 1);
        final long next = nextIncludedDay(first + index * length + days);
        // rounded up from the day, or the first day of its week, to a whole number of intervals..
        return -Math.floorDiv(first - (next - Math.floorMod(next - first, days)), length);
    }

    /**
     * The start of the next hour of the local time, or the clock change before it. A clock can change by part of an
     * hour, so the hours after a change don't start a whole number of hours after those before it.
     */
    private static Temporal nextHour(Temporal date) {
        final Duration sinceHour = Duration.ofNanos(date.getLong(ChronoField.NANO_OF_DAY)
                % ChronoUnit.HOURS.getDuration().toNanos());
        final Temporal hour = date.plus(ChronoUnit.HOURS.getDuration().minus(sinceHour));
        final ZoneOffsetTransition change = nextClockChange(date);
        return change != null && TemporalAdapter.isBefore(change.getInstant(), hour)
                ? date.plus(Duration.between(Instant.from(date), change.getInstant())) : hour;
    }

    private Temporal nextIncludedMinute(Temporal date) {
        final long nanosPerMinute = ChronoUnit.MINUTES.getDuration().toNanos();
        Temporal minute = date;
        do {
            minute = minute.plus(nanosPerMinute - minute.getLong(ChronoField.NANO_OF_DAY) % nanosPerMinute,
                    ChronoUnit.NANOS);
        } while (!isIncludedMinute(minute));
        return minute;
    }

    /**
     * The start of a later day in the zone of a date, or an earlier clock change that goes back to an included day.
     */
    private Temporal startOfDay(Temporal date, long epochDay) {
        if (!(date instanceof ZonedDateTime)) {
            return atStartOfDay(date, epochDay);
        }
        final ZonedDateTime start = atStartOfDay((ZonedDateTime) date, epochDay);
        ZonedDateTime from = (ZonedDateTime) date;
        ZoneOffsetTransition change = nextClockChange(from);
        while (change != null && change.getInstant().isBefore(start.toInstant())) {
            from = change.getInstant().atZone(start.getZone());
            if (change.isOverlap() && isIncludedDay(epochDay(from))) {
                return from;
            }
            change = nextClockChange(from);
        }
        return start;
    }

    /**
     * The first time of a day in the zone of a date, which is on a later day if the zone skips the day.
     */
    @SuppressWarnings("unchecked")
    private static <D extends Temporal> D atStartOfDay(D date, long epochDay) {
        if (date instanceof ZonedDateTime) {
            return (D) LocalDate.ofEpochDay(epochDay).atStartOfDay(((ZonedDateTime) date).getZone());
        }
        final D day = withEpochDay(date, epochDay);
        return day.isSupported(ChronoField.NANO_OF_DAY) ? (D) day.with(ChronoField.NANO_OF_DAY, 0) : day;
    }

    /**
     * The next clock change in the zone of a date, or null if there is none that is later than the date.
     */
    private static @Nullable ZoneOffsetTransition nextClockChange(Temporal date) {
        if (!(date instanceof ZonedDateTime)) {
            return null;
        }
        final Instant instant = ((ZonedDateTime) date).toInstant();
        final ZoneOffsetTransition change = ((ZonedDateTime) date).getZone().getRules().nextTransition(instant);
        return change != null && change.getInstant().isAfter(instant) ? change : null;
    }

    /**
     * @return the first period from the specified one that is represented by the date or a later one, or is past the
     * years that rules are calculated in
     */
    private long firstNotBefore(T seed, long index, Temporal date) {
        if (!isPeriodBefore(seed, index, date)) {
            return index;
        }
        // search exponentially, then binary search between the last period before the date and the first after it..
        long step = 1;
        while (isPeriodBefore(seed, index + step, date)) {
            step *= 2;
        }
        long low = index + step / 2;
        long high = index + step;
        while (high - low > 1) {
            final long mid = low + (high - low) / 2;
            if (isPeriodBefore(seed, mid, date)) {
                low = mid;
            } else {
                high = mid;
            }
        }
        return high;
    }

    private boolean isPeriodBefore(T seed, long index, Temporal date) {
        final T period = getPeriod(seed, index);
        return period != null && TemporalAdapter.isBefore(period, date);
    }

    /**
     * Whether a period can have a date that is not before the dates of the next period: SKIP can move the last days
     * of one period to the first day of the next, or the other way round, and so can a clock that goes forward at
     * midnight with the last times of a day.
     */
    boolean isOverlapping(T seed) {
        return (skip != Recur.Skip.OMIT && isAdjacent()) || (seed instanceof ZonedDateTime && hasDays(seed));
    }

    /**
     * Whether the periods are months or years that follow each other, so that one can have dates in the next.
     * Week-based years (BYWEEKNO) don't share dates.
     */
    private boolean isAdjacent() {
        return recur.getInterval() <= 1 && weekNos.isEmpty() && (frequency == Frequency.MONTHLY || frequency == Frequency.YEARLY);
    }

    /**
     * Applies the rule parts that select days.
     *
     * @param seed  the start date of the first instance of the recurrence
     * @param index the number of the period
     * @return the dates of the period in order, with the time of day of the seed. Those of a DAILY, WEEKLY, MONTHLY or
     * YEARLY rule are local times: see {@link #atZone}
     */
    List<T> getDates(T seed, long index) {
        if (!hasDays(seed)) {
            final T period = getPeriod(seed, index);
            // the calendar is not needed, so any temporal type is supported, without parts that limit the days..
            return period != null && ((recur.getMonthList().isEmpty() && yearDays.isEmpty() && monthDays.isEmpty()
                    && weekDays.isEmpty()) || isIncludedDay(epochDay(period)))
                    ? Collections.singletonList(period) : Collections.emptyList();
        }
        final OptionalLong firstDay = getFirstDay(seed, index);
        if (!firstDay.isPresent()) {
            return Collections.emptyList();
        }
        final T localSeed = withZoneSameLocal(seed, ZoneOffset.UTC);
        return selectDays(firstDay.getAsLong(), epochDay(seed)).sorted().distinct().filter(day -> isDayOfZone(seed, day))
                .mapToObj(day -> withEpochDay(localSeed, day)).collect(Collectors.toList());
    }

    private LongStream selectDays(long firstDay, long seedDay) {
        if (frequency == Frequency.DAILY) {
            return LongStream.of(firstDay).filter(this::isIncludedDay);
        } else if (frequency == Frequency.WEEKLY) {
            return LongStream.range(firstDay, firstDay + 7).filter(d -> isInWeekDays(d, seedDay) && isIncludedDay(d));
        }
        final RScaleCalendar.Date date = calendar.dateOf(firstDay);
        return frequency == Frequency.MONTHLY ? monthlyDays(date, seedDay) : yearlyDays(date.year, seedDay);
    }

    /**
     * Whether the zone of the seed has a day. A zone that changed sides of the date line skipped one, which is ignored
     * (RFC 5545 section 3.3.10). The RFC says to ignore a local time that doesn't exist as well, but on a day that the
     * zone has, such a time is kept to match rules without RSCALE: see {@link #atZone}.
     */
    private boolean isDayOfZone(T seed, long epochDay) {
        return epochDay(atStartOfDay(seed, epochDay)) == epochDay;
    }

    /**
     * Applies the zone of the seed to the local times of {@link #getDates}, which are in UTC as that has every local
     * time. Of a repeated time the first is used (RFC 5545 section 3.3.5). A time that the zone skips is moved by the
     * length of the clock change, as in rules without RSCALE, although RFC 5545 section 3.3.10 says to ignore it.
     */
    List<T> atZone(T seed, List<T> dates) {
        if (!(seed instanceof ZonedDateTime) || !hasDays(seed)) {
            return dates;
        }
        final ZoneId zone = ((ZonedDateTime) seed).getZone();
        return dates.stream().map(date -> withZoneSameLocal(date, zone)).collect(Collectors.toList());
    }

    @SuppressWarnings("unchecked")
    private static <D extends Temporal> D withZoneSameLocal(D date, ZoneId zone) {
        return date instanceof ZonedDateTime
                ? (D) ((ZonedDateTime) date).toLocalDateTime().atZone(zone) : date;
    }

    private LongStream monthlyDays(RScaleCalendar.Date date, long seedDay) {
        final long start = calendar.monthStart(date.year, date.month);
        if (!isInMonths(start)) {
            return LongStream.empty();
        }
        return monthDays(date.year, date.month, seedDay).filter(this::isInYearDays);
    }

    private LongStream yearlyDays(long year, long seedDay) {
        final long start = calendar.yearStart(year);
        final LongStream wholeYear = LongStream.range(start, start + calendar.lengthOfYear(year));
        if (!weekNos.isEmpty()) {
            final long firstWeek = firstWeek(year);
            final int weeks = (int) (firstWeek(year + 1) - firstWeek) / 7;
            return LongStream.range(firstWeek, firstWeek + weeks * 7L)
                    .filter(d -> isSelected(weekNos, (int) (d - firstWeek) / 7 + 1, weeks))
                    // BYYEARDAY and BYMONTHDAY select the days of the week if there is no BYDAY..
                    .filter(d -> (weekDays.isEmpty() && !(yearDays.isEmpty() && monthDays.isEmpty()))
                            || isInWeekDays(d, seedDay))
                    .filter(d -> isInMonths(d) && isInYearDays(d) && isInMonthDays(d));
        }
        if (!yearDays.isEmpty()) {
            final LongPredicate byDay = recur.getMonthList().isEmpty() ? this::isWeekDayOfYear : this::isWeekDayOfMonth;
            final LongStream days = wholeYear.filter(d -> isInYearDays(d) && isInMonths(d) && isInMonthDays(d));
            return (recur.getMonthList().isEmpty() && monthDays.isEmpty()
                    ? LongStream.concat(days, movedYearDays(year)) : days).filter(byDay);
        }
        if (!recur.getMonthList().isEmpty()) {
            return months.stream().flatMapToLong(month -> month > calendar.getMonthsInYear()
                    ? monthDays(year + 1, 1, seedDay) : monthDays(year, month, seedDay));
        }
        if (!monthDays.isEmpty()) {
            // BYMONTHDAY expands to days of every month of the year (RFC 5545 section 3.3.10)..
            return LongStream.rangeClosed(1, calendar.getMonthsInYear())
                    .flatMap(month -> monthDays.stream().flatMapToLong(d -> resolve(year, (int) month, d)))
                    .filter(this::isWeekDayOfYear);
        }
        if (!weekDays.isEmpty()) {
            return wholeYear.filter(this::isWeekDayOfYear);
        }
        final RScaleCalendar.Date seedDate = calendar.dateOf(seedDay);
        return resolve(year, seedDate.month, seedDate.day);
    }

    /**
     * The days that SKIP moves the BYYEARDAY values to that a year doesn't have, as for a day of a month.
     */
    private LongStream movedYearDays(long year) {
        final int length = calendar.lengthOfYear(year);
        return yearDays.stream().filter(day -> Math.abs(day) > length)
                .flatMapToLong(day -> move(calendar.yearStart(year), length, day > 0));
    }

    /**
     * The days that BYMONTHDAY and BYDAY select in a month, or the day of the seed without them.
     */
    private LongStream monthDays(long year, int month, long seedDay) {
        if (monthDays.isEmpty() && weekDays.isEmpty()) {
            return resolve(year, month, calendar.dateOf(seedDay).day);
        }
        if (monthDays.isEmpty()) {
            final long start = calendar.monthStart(year, month);
            return LongStream.range(start, start + calendar.lengthOfMonth(year, month)).filter(this::isWeekDayOfMonth);
        }
        return monthDays.stream().flatMapToLong(d -> resolve(year, month, d)).filter(this::isWeekDayOfMonth);
    }

    /**
     * A day of a month. If the month doesn't have the day, SKIP omits it or moves it to the nearest day before or
     * after it that exists (RFC 7529 section 4.1).
     */
    private LongStream resolve(long year, int month, int day) {
        final long start = calendar.monthStart(year, month);
        final int length = calendar.lengthOfMonth(year, month);
        final int dayOfMonth = day > 0 ? day : length + day + 1;
        if (dayOfMonth >= 1 && dayOfMonth <= length) {
            return LongStream.of(start + dayOfMonth - 1);
        }
        return move(start, length, day > 0);
    }

    /**
     * Applies SKIP to a day past the end of a month or year, or before its start.
     */
    private LongStream move(long start, int length, boolean pastEnd) {
        final long next = pastEnd ? start + length : start;
        switch (skip) {
            case BACKWARD: return LongStream.of(next - 1);
            case FORWARD: return LongStream.of(next);
            default: return LongStream.empty();
        }
    }

    /**
     * The first day of week number one, the first week with at least four days in the year (RFC 5545 section 3.3.10).
     */
    private long firstWeek(long year) {
        return startOfWeek(calendar.yearStart(year) + 3);
    }

    /**
     * The year that the week of a day belongs to, which can be the one before or after the year of the day.
     */
    private long weekBasedYear(long year, long epochDay) {
        if (epochDay < firstWeek(year)) {
            return year - 1;
        }
        return epochDay < firstWeek(year + 1) ? year : year + 1;
    }

    private long startOfWeek(long epochDay) {
        return epochDay - Math.floorMod(dayOfWeek(epochDay).getValue() - weekStart.getValue(), 7);
    }

    private long nextIncludedDay(long epochDay) {
        long day = epochDay;
        for (int i = 0; i < MAX_EXCLUDED && !isIncludedDay(day); i++) {
            if (isInMonths(day)) {
                day++;
            } else {
                final RScaleCalendar.Date date = calendar.dateOf(day);
                day += calendar.lengthOfMonth(date.year, date.month) - date.day + 1;
            }
        }
        return day;
    }

    /**
     * Whether a day meets the parts that limit a rule with periods shorter than a month.
     */
    private boolean isIncludedDay(long epochDay) {
        return isInMonths(epochDay) && isInMonthDays(epochDay) && isInYearDays(epochDay)
                && (frequency == Frequency.WEEKLY || isWeekDayOfMonth(epochDay));
    }

    private boolean isIncludedHour(Temporal date) {
        return hours.isEmpty() || hours.contains(date.get(ChronoField.HOUR_OF_DAY));
    }

    private boolean isIncludedMinute(Temporal date) {
        return minutes.isEmpty() || minutes.contains(date.get(ChronoField.MINUTE_OF_HOUR));
    }

    private boolean isInMonths(long epochDay) {
        if (recur.getMonthList().isEmpty()) {
            return true;
        }
        final int month = calendar.dateOf(epochDay).month;
        return months.contains(month) || (month == 1 && months.contains(calendar.getMonthsInYear() + 1));
    }

    private boolean isInMonthDays(long epochDay) {
        if (monthDays.isEmpty()) {
            return true;
        }
        final RScaleCalendar.Date date = calendar.dateOf(epochDay);
        return isSelected(monthDays, date.day, calendar.lengthOfMonth(date.year, date.month));
    }

    private boolean isInYearDays(long epochDay) {
        if (yearDays.isEmpty()) {
            return true;
        }
        final long year = calendar.dateOf(epochDay).year;
        return isSelected(yearDays, (int) (epochDay - calendar.yearStart(year)) + 1, calendar.lengthOfYear(year));
    }

    /**
     * Whether a day of a week is one of BYDAY, or the day of the seed without BYDAY.
     */
    private boolean isInWeekDays(long epochDay, long seedDay) {
        final DayOfWeek dayOfWeek = dayOfWeek(epochDay);
        return weekDays.isEmpty() ? dayOfWeek == dayOfWeek(seedDay) : weekDays.containsKey(dayOfWeek);
    }

    private boolean isWeekDayOfMonth(long epochDay) {
        if (weekDays.isEmpty()) {
            return true;
        }
        final RScaleCalendar.Date date = calendar.dateOf(epochDay);
        return isWeekDay(epochDay, date.day, calendar.lengthOfMonth(date.year, date.month));
    }

    private boolean isWeekDayOfYear(long epochDay) {
        if (weekDays.isEmpty()) {
            return true;
        }
        final long year = calendar.dateOf(epochDay).year;
        return isWeekDay(epochDay, (int) (epochDay - calendar.yearStart(year)) + 1, calendar.lengthOfYear(year));
    }

    /**
     * Whether a day is one of BYDAY, with offsets that count within the month or year it has the position in.
     */
    private boolean isWeekDay(long epochDay, int position, int length) {
        final Set<Integer> offsets = weekDays.get(dayOfWeek(epochDay));
        return offsets != null && (offsets.contains(0) || offsets.contains((position - 1) / 7 + 1)
                || offsets.contains(-((length - position) / 7 + 1)));
    }

    /**
     * Whether a position from 1 to the length is one of the values, which count from the end if negative.
     */
    private static boolean isSelected(Set<Integer> values, int position, int length) {
        return values.contains(position) || values.contains(position - length - 1);
    }

    private static DayOfWeek dayOfWeek(long epochDay) {
        // the epoch, 1970-01-01, is a Thursday..
        return DayOfWeek.THURSDAY.plus(epochDay % 7);
    }

    /**
     * The local date of a temporal. As in the Gregorian rules, a type without one (such as Instant) is only
     * supported with relaxed validation, in the default time zone.
     */
    private static long epochDay(Temporal date) {
        if (date.isSupported(ChronoField.EPOCH_DAY)) {
            return date.getLong(ChronoField.EPOCH_DAY);
        } else if (CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION)) {
            return TemporalAdapter.toLocalTime(date, TimeZones.getDefault().toZoneId()).toLocalDate().toEpochDay();
        }
        throw new IllegalArgumentException("Invalid temporal type for this rule");
    }

    @SuppressWarnings("unchecked")
    private static <D extends Temporal> D withEpochDay(D date, long epochDay) {
        return (D) date.with(ChronoField.EPOCH_DAY, epochDay);
    }
}
