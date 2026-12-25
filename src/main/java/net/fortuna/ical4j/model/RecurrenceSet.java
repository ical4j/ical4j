package net.fortuna.ical4j.model;

import net.fortuna.ical4j.util.Configurator;
import org.jspecify.annotations.Nullable;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAmount;
import java.time.temporal.TemporalQueries;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneRules;
import java.util.*;
import java.util.stream.Collectors;

/*
 * Copyright (c) 2026, Ben Fortuna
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
public class RecurrenceSet<T extends Temporal> extends TreeSet<Period<T>> {

    public static class Builder<T extends Temporal> {

        private @Nullable T start;

        private @Nullable T end;

        private @Nullable TemporalAmount duration;

        private List<? extends T> recurrenceDates = new ArrayList<>();

        private Set<Period<T>> recurrencePeriods = new HashSet<>();

        private List<Recur<T>> recurrenceRules = new ArrayList<>();

        private List<? extends T> exceptionDates = new ArrayList<>();

        private List<Recur<T>> exceptionRules = new ArrayList<>();

        private @Nullable Period<? extends Temporal> period;

        private int maxPeriods = Configurator.getIntProperty(RecurrenceSupport.KEY_MAX_PERIODS)
                .orElse(RecurrenceSupport.DEFAULT_MAX_PERIODS);

        public Builder<T> start(@Nullable T start) {
            this.start = start;
            return this;
        }

        public  Builder<T> end(@Nullable T end) {
            this.end = end;
            return this;
        }

        public Builder<T> duration(@Nullable TemporalAmount duration) {
            this.duration = duration;
            return this;
        }

        public Builder<T> recurrenceDates(List<? extends T> recurrenceDates) {
            this.recurrenceDates = recurrenceDates;
            return this;
        }

        public Builder<T> recurrencePeriods(Set<Period<T>> recurrencePeriods) {
            this.recurrencePeriods = recurrencePeriods;
            return this;
        }

        public Builder<T> recurrenceRules(List<Recur<T>> recurrenceRules) {
            this.recurrenceRules = recurrenceRules;
            return this;
        }

        public Builder<T> exceptionDates(List<? extends T> exceptionDates) {
            this.exceptionDates = exceptionDates;
            return this;
        }

        public Builder<T> exceptionRules(List<Recur<T>> exceptionRules) {
            this.exceptionRules = exceptionRules;
            return this;
        }

        /**
         * Bounds the recurrence set. The period start is inclusive and the period end is exclusive: occurrences
         * that start before the period but overlap it are included, occurrences starting exactly at the period
         * end are not. A zero-length period is a point query (see {@link #build()}).
         * @param period the query period
         * @return this builder
         */
        public Builder<T> period(Period<? extends Temporal> period) {
            this.period = period;
            return this;
        }

        /**
         * Limits the dates generated from the recurrence rules, and separately from the exception rules, to the
         * specified number. The default is set by {@link RecurrenceSupport#KEY_MAX_PERIODS}.
         * @param maxPeriods the most dates generated, or a value less than 1 for no limit
         * @return this builder
         */
        public Builder<T> maxPeriods(int maxPeriods) {
            this.maxPeriods = maxPeriods;
            return this;
        }

        /**
         * Builds the recurrence set.
         * @return the occurrences overlapping the period
         * @throws IllegalArgumentException if the recurrence or exception rules generate more dates than the limit
         * set by {@link #maxPeriods(int)}
         */
        public RecurrenceSet<T> build() {
            final T startDate = Objects.requireNonNull(start, "start");
            final Period<? extends Temporal> bounds = Objects.requireNonNull(period, "period");
            RecurrenceSet<T> recurrenceSet = new RecurrenceSet<>();

            // if no end or duration specified, end date equals start date..
            // unless the start date represents a date value, in which case
            // the effective duration is 1 day..
            final TemporalAmount effectiveDuration;
            if (duration != null) {
                effectiveDuration = duration;
            } else if (end == null) {
                if (startDate.isSupported(ChronoField.SECOND_OF_DAY)) {
                    effectiveDuration = Duration.ZERO;
                } else {
                    effectiveDuration = java.time.Period.ofDays(1);
                }
            }
            // if an explicit event duration is not specified, derive a value for recurring
            // periods from the end date..
            else {
                effectiveDuration = TemporalAmountAdapter.between(startDate, end).getDuration();
            }

            // add recurrence dates..
            recurrenceSet.addAll(recurrenceDates.stream()
                    .map(date -> new Period<T>(date, effectiveDuration))
                    .filter(p -> withinBounds(bounds, p))
                    .collect(Collectors.toList()));

            // allow for recurrence rules that start prior to the specified period
            // but still intersect with it..
            final Temporal startMinusDuration = searchStart(startDate, bounds.getStart(), effectiveDuration);

            // add recurrence rules..
            if (!recurrenceRules.isEmpty()) {
                recurrenceSet.addAll(ruleDates(recurrenceRules, startDate, startMinusDuration, bounds, "recurrence")
                        .stream().map(date -> new Period<>(date, effectiveDuration))
                        .filter(p -> withinBounds(bounds, p))
                        .collect(Collectors.toList()));
            } else {
                // add initial instance if intersection with the specified period..
                Period<T> initialPeriod = new Period<>(startDate, effectiveDuration);
                if (withinBounds(bounds, initialPeriod)) {
                    recurrenceSet.add(initialPeriod);
                }
            }

            // A PERIOD-valued RDATE specifies the duration of the occurrence at that start (RFC 5545, 3.8.5.3).
            if (!recurrencePeriods.isEmpty()) {
                Set<T> periodStarts = new TreeSet<>(TemporalComparator.INSTANCE);
                recurrencePeriods.forEach(p -> periodStarts.add(p.getStart()));
                recurrenceSet.removeIf(p -> periodStarts.contains(p.getStart()));
                recurrencePeriods.stream().filter(p -> withinBounds(bounds, p)).forEach(recurrenceSet::add);
            }

            // subtract exception dates..
            if (!exceptionDates.isEmpty()) {
                ExceptionIndex exceptions = new ExceptionIndex(exceptionDates);
                recurrenceSet.removeIf(r -> exceptions.contains(r.getStart()));
            }

            // subtract exception rules, matching occurrence starts as for exception dates..
            List<T> exceptionRuleDates = ruleDates(exceptionRules, startDate, startMinusDuration, bounds,
                    "exception");
            if (!exceptionRuleDates.isEmpty()) {
                ExceptionIndex exceptions = new ExceptionIndex(exceptionRuleDates);
                recurrenceSet.removeIf(r -> exceptions.contains(r.getStart()));
            }

            return recurrenceSet;
        }

        /**
         * Returns the dates of the specified rules from the search start to the period end, generating at most
         * {@link #maxPeriods} in total. The search start can lie long before the period (see
         * {@link #searchStart(Temporal, Temporal, TemporalAmount)}), and every date from there overlaps the period,
         * so the set itself is large rather than the search wasteful; the limit applies as the dates are generated,
         * before they are held (GHSA-948p-w3h8-6prc).
         */
        private List<T> ruleDates(List<Recur<T>> rules, T startDate, Temporal searchStart,
                                  Period<? extends Temporal> bounds, String kind) {
            final List<T> dates = new ArrayList<>();
            for (Recur<T> rule : rules) {
                final int maxCount = maxPeriods > 0 ? maxPeriods - dates.size() + 1 : -1;
                dates.addAll(rule.getDates(startDate, searchStart, bounds.getEnd(), maxCount));
                if (maxPeriods > 0 && dates.size() > maxPeriods) {
                    throw new IllegalArgumentException(String.format(
                            "The %s rules generate more than %d dates from %s to %s (%s)", kind, maxPeriods,
                            searchStart, bounds.getEnd(), RecurrenceSupport.KEY_MAX_PERIODS));
                }
            }
            return dates;
        }

        private static Temporal searchStart(Temporal seed, Temporal from, TemporalAmount duration) {
            if (duration instanceof Duration && !from.isSupported(ChronoUnit.SECONDS)) {
                // A date-only bound cannot subtract a time-based amount (#736).
                return from.minus(((Duration) duration).toDays() + 1, ChronoUnit.DAYS);
            }
            if (duration instanceof java.time.Period && seed.isSupported(ChronoField.INSTANT_SECONDS)
                    && from.isSupported(ChronoField.INSTANT_SECONDS)) {
                java.time.Period period = (java.time.Period) duration;
                if (period.getYears() == 0 && period.getMonths() == 0 && period.getDays() > 0) {
                    return daySearchStart(Instant.from(from), period.getDays(), seed.query(TemporalQueries.zone()));
                }
            }
            return from.minus(duration);
        }

        private static Instant daySearchStart(Instant from, int days, @Nullable ZoneId zone) {
            Instant nominal = from.minus(days, ChronoUnit.DAYS);
            if (zone == null || zone.getRules().isFixedOffset()) {
                return nominal;
            }
            // A nominal day lasts longer than 24 hours if the start offset exceeds the end offset.
            // The difference between any two offsets bounds how far either endpoint can lie outside
            // the UTC estimate. Inspect only these short windows, even for a multi-week event.
            int span = ZoneOffset.MAX.getTotalSeconds() - ZoneOffset.MIN.getTotalSeconds();
            Instant earliest = nominal.isBefore(Instant.MIN.plusSeconds(span))
                    ? Instant.MIN : nominal.minusSeconds(span);
            ZoneRules rules = zone.getRules();
            try {
                int startOffset = offsetsBetween(rules, earliest, nominal).getMax();
                // Use the pre-gap offset when adding days rolls a missing local end time forward.
                int endOffset = offsetsBetween(rules, from.minusSeconds(span), from.plusSeconds(span)).getMin();
                return nominal.minusSeconds(Math.max(0, startOffset - endOffset));
            } catch (DateTimeException outsideZoneRange) {
                // Instant spans a wider range than the civil dates used by zone rules.
                return earliest;
            }
        }

        private static IntSummaryStatistics offsetsBetween(ZoneRules rules, Instant from, Instant to) {
            IntSummaryStatistics offsets = new IntSummaryStatistics();
            offsets.accept(rules.getOffset(from).getTotalSeconds());
            Instant cursor = from;
            for (ZoneOffsetTransition change = rules.nextTransition(cursor);
                    change != null && !change.getInstant().isAfter(to);
                    change = rules.nextTransition(cursor)) {
                if (!change.getInstant().isAfter(cursor)) {
                    // Rules built from a VTIMEZONE can return the same transition again, e.g. for two onsets at
                    // one instant or a yearly change at midnight on 1 January. Stop rather than loop forever
                    // (GHSA-fphm-m8hv-mwrh): the caller then falls back to the widest search start.
                    throw new DateTimeException("Zone rules do not advance past " + cursor);
                }
                offsets.accept(change.getOffsetAfter().getTotalSeconds());
                cursor = change.getInstant();
            }
            return offsets;
        }

        /**
         * Exception dates indexed by the instant {@link TemporalComparator} places them at. An occurrence start
         * matches an exception date when {@link TemporalComparator#compare(Temporal, Temporal)} finds them equal, as
         * before, but only the exception dates at the occurrence's instant are compared, rather than every exception
         * date for every occurrence (GHSA-64gr-c3f3-rcfr). Two temporals the comparator finds equal resolve to the
         * same instant, so no match is lost.
         */
        private static final class ExceptionIndex {

            private final TemporalComparator comparator = TemporalComparator.INSTANCE;

            private final Map<Instant, Set<Temporal>> byInstant = new HashMap<>();

            // temporal types the comparator has no instant for, compared with every occurrence as before..
            private final List<Temporal> unindexed = new ArrayList<>();

            ExceptionIndex(Collection<? extends Temporal> exceptionDates) {
                for (Temporal date : exceptionDates) {
                    Instant instant = comparator.toInstant(date);
                    if (instant != null) {
                        byInstant.computeIfAbsent(instant, k -> new HashSet<>()).add(date);
                    } else {
                        unindexed.add(date);
                    }
                }
            }

            boolean contains(Temporal start) {
                Instant instant = comparator.toInstant(start);
                if (instant == null) {
                    // an occurrence start without an instant can only be compared with every exception date..
                    return byInstant.values().stream().flatMap(Set::stream).anyMatch(date -> matches(start, date))
                            || unindexed.stream().anyMatch(date -> matches(start, date));
                }
                return byInstant.getOrDefault(instant, Collections.emptySet()).stream()
                        .anyMatch(date -> matches(start, date))
                        || unindexed.stream().anyMatch(date -> matches(start, date));
            }

            private boolean matches(Temporal start, Temporal date) {
                return comparator.compare(start, date) == 0;
            }
        }

        /**
         * Decides whether an occurrence belongs to the recurrence set bounded by the query period.
         *
         * <p>The query period is half-open: an occurrence is included when it overlaps
         * {@code [bounds.getStart(), bounds.getEnd())}. So an occurrence starting exactly at the period end,
         * or ending exactly at the period start, is not included. The one exception is a zero-length
         * query period, which is a point-in-time query and matches an occurrence that starts at, or is in
         * progress at, that instant (relied on by {@code VEvent.getOccurrence}).</p>
         *
         * <p>A zero-length occurrence (no {@code DTEND}/{@code DURATION} on a date-time value, or
         * {@code DTEND} equal to {@code DTSTART}) has no extent to overlap with, so it is included when its
         * instant lies in {@code [bounds.getStart(), bounds.getEnd())}, consistent with
         * {@link Period#intersects(Period)} (issue #82).</p>
         *
         * <p>Comparisons use {@link TemporalComparator} so the period and the occurrence may be of different
         * temporal types.</p>
         */
        private static boolean withinBounds(Period<? extends Temporal> bounds, Period<?> occurrence) {
            final TemporalComparator cmp = TemporalComparator.INSTANCE;
            if (cmp.compare(bounds.getStart(), bounds.getEnd()) == 0) {
                // point query..
                int startCmp = cmp.compare(occurrence.getStart(), bounds.getStart());
                return startCmp == 0 || (startCmp < 0 && cmp.compare(bounds.getStart(), occurrence.getEnd()) < 0);
            }
            if (cmp.compare(occurrence.getStart(), occurrence.getEnd()) == 0) {
                // zero-length occurrence: included when its instant is within the half-open window..
                return cmp.compare(bounds.getStart(), occurrence.getStart()) <= 0
                        && cmp.compare(occurrence.getStart(), bounds.getEnd()) < 0;
            }
            return cmp.compare(bounds.getStart(), occurrence.getEnd()) < 0
                    && cmp.compare(occurrence.getStart(), bounds.getEnd()) < 0;
        }
    }
}
