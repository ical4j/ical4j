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
package net.fortuna.ical4j.model.component;

import net.fortuna.ical4j.model.*;
import net.fortuna.ical4j.model.property.*;
import net.fortuna.ical4j.validate.ComponentValidator;
import net.fortuna.ical4j.validate.ValidationException;
import net.fortuna.ical4j.validate.ValidationResult;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.*;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static net.fortuna.ical4j.model.Property.*;

/**
 * $Id$ [05-Apr-2004]
 * <p/>
 * Defines an iCalendar sub-component representing a timezone observance. Class made abstract such that only Standard
 * and Daylight instances are valid.
 *
 * @author Ben Fortuna
 */
public abstract class Observance extends Component implements TimeZonePropertyAccessor {

    /**
     *
     */
    private static final long serialVersionUID = 2523330383042085994L;

    /**
     * one of 'standardc' or 'daylightc' MUST occur and each MAY occur more than once.
     */
    public static final String STANDARD = "STANDARD";

    /**
     * Token for daylight observance.
     */
    public static final String DAYLIGHT = "DAYLIGHT";

    /**
     * Fixed upper bound on the number of onsets expanded from a single observance RRULE, shared by
     * every site that expands an observance over an internally chosen window (this class and
     * {@link net.fortuna.ical4j.model.ZoneRulesBuilder}). A real timezone observance recurs yearly,
     * so even a definition spanning the whole representable range stays far below this; the cap only
     * bites on a crafted observance with a sub-yearly frequency (e.g. {@code FREQ=HOURLY}) and an
     * early DTSTART, which would otherwise expand to millions of onsets from a few hundred bytes of
     * parsed calendar data.
     * <p>
     * This is a hard cap on the number of generated onsets. It is distinct from the configurable
     * {@code net.fortuna.ical4j.recur.maxincrementcount} recurrence setting, which bounds the number
     * of consecutive increment steps that yield no candidate rather than the number of instances
     * produced; the two happen to share the same default value.
     */
    public static final int MAX_RECURRENCE_ONSETS = 1000;

    /**
     * Fixed upper bound on the work spent expanding the RRULEs of one observance over an internally chosen window,
     * summed over all of its RRULEs. The work of one RRULE is estimated before it is expanded as the number of
     * recurrence periods in the window multiplied by {@link Recur#getMaxCandidatesPerPeriod()}; a rule whose
     * estimate exceeds what is left of this budget is not expanded.
     * <p>
     * A real observance recurs yearly with one candidate per period, so even a definition starting in the year
     * 1601 (as Microsoft Outlook writes them) uses less than a tenth of this. Without it the onset cap
     * ({@link #MAX_RECURRENCE_ONSETS}) bounded each RRULE line separately but not the observance, and a sparse
     * sub-daily rule (e.g. {@code FREQ=SECONDLY;INTERVAL=4;BYMINUTE=0;BYSECOND=0}) walked close to a million empty
     * periods per line while yielding fewer onsets than the cap.
     */
    public static final long MAX_RECURRENCE_EXPANSION = 5_000;

    private static final Logger LOG = LoggerFactory.getLogger(Observance.class);

    // TODO: clear cache when observance definition changes (??)
    // onsets are kept as epoch milliseconds only: every onset is at TZOFFSETFROM, so the date-time is rebuilt from
    // the instant when it is returned, and an observance holding the full onset cap retains 8 KB rather than ~100 KB
    private long @Nullable [] onsetsMillisec;
    //    private Map onsets = new TreeMap();
    private @Nullable OffsetDateTime initialOnset = null;

    /* If this is set we have rrules. If we get a date after this rebuild onsets */
    private @Nullable OffsetDateTime onsetLimit;

    /**
     * Constructs a timezone observance with the specified name and no properties.
     *
     * @param name the name of this observance component
     */
    protected Observance(final String name) {
        super(name);
    }

    /**
     * Constructor protected to enforce use of sub-classes from this library.
     *
     * @param name       the name of the time type
     * @param properties a list of properties
     */
    protected Observance(final String name, final PropertyList properties) {
        super(name, properties);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ValidationResult validate(final boolean recurse) throws ValidationException {
        var result = ComponentValidator.OBSERVANCE_ITIP.validate(this);
        if (recurse) {
            result = result.merge(validateProperties());
        }
        return result;
    }

    /**
     * Returns the latest applicable onset of this observance for the specified date.
     *
     * @param date the latest date that an observance onset may occur
     * @return the latest applicable observance date or null if there is no applicable observance onset for the
     * specified date
     */
    public final @Nullable OffsetDateTime getLatestOnset(final Temporal date) {
        if (!TemporalAdapter.isDateTimePrecision(date)) {
            throw new UnsupportedOperationException("Unable to get timezone observance for date-only temporal.");
        }

        TzOffsetTo offsetTo = getRequiredProperty(TZOFFSETTO);

        TzOffsetFrom offsetFrom = getRequiredProperty(TZOFFSETFROM);

        // the specified instant, compared with each onset as an instant
        var offsetDate = Instant.from(date).atOffset(offsetTo.getOffset());

        // onsets are local times at TZOFFSETFROM (RFC 5545 section 3.6.5); RRULE onsets are generated from the
        // initial onset as a seed, so a BYDAY rule is applied to the local date of each onset

        if (initialOnset == null) {
            try {
                DtStart<?> dtStart = getRequiredProperty(DTSTART);
                if (dtStart.getDate().isSupported(ChronoField.HOUR_OF_DAY)) {
                    initialOnset = LocalDateTime.from(dtStart.getDate()).atOffset(offsetFrom.getOffset());
                } else {
                    initialOnset = LocalDate.from(dtStart.getDate()).atStartOfDay().atOffset(offsetFrom.getOffset());
                }
            } catch (ConstraintViolationException e) {
                LOG.warn("Unexpected error calculating initial onset - applying default", e);
                initialOnset = LocalDateTime.ofEpochSecond(0,0,
                        offsetFrom.getOffset()).atOffset(offsetFrom.getOffset());
            }
        }

        // observance not applicable if date is before the effective date of this observance..
        if (TemporalAdapter.isBefore(offsetDate, initialOnset)) {
            return null;
        }

        final long[] cachedOnsetsMillisec = onsetsMillisec;
        if (cachedOnsetsMillisec != null &&
                (onsetLimit == null || TemporalAdapter.isBefore(offsetDate, onsetLimit))) {

            return getCachedOnset(offsetDate, cachedOnsetsMillisec, offsetFrom.getOffset());
        }

        var onset = initialOnset;

        // collect all onsets for the purposes of caching..
        final List<OffsetDateTime> cacheableOnsets = new ArrayList<>();
        cacheableOnsets.add(initialOnset);

        // check rdates for latest applicable onset..
        final List<RDate<LocalDateTime>> rdates = getProperties(RDATE);
        for (RDate<LocalDateTime> rdate : rdates) {
            if (rdate.getPeriods().isPresent()) {
                for (var rdatePeriod : rdate.getPeriods().get()) {
                    final var rdateOnset = rdatePeriod.getStart().atOffset(offsetFrom.getOffset());
                    if (!rdateOnset.isAfter(offsetDate) && rdateOnset.isAfter(onset)) {
                        onset = rdateOnset;
                    }
                    cacheableOnsets.add(rdateOnset);
                }
            } else {
                for (final Temporal rdateDate : ((RDate<?>) rdate).getDates()) {
                    // RDATE values are DATE-TIME (RFC 5545 section 3.6.5); a DATE is taken as the start of that day,
                    // as for DTSTART above
                    final var rdateOnset = (rdateDate.isSupported(ChronoField.HOUR_OF_DAY)
                            ? LocalDateTime.from(rdateDate) : LocalDate.from(rdateDate).atStartOfDay())
                            .atOffset(offsetFrom.getOffset());
                    if (!rdateOnset.isAfter(offsetDate) && rdateOnset.isAfter(onset)) {
                        onset = rdateOnset;
                    }
                    /*
                     * else if (rdateOnset.after(date) && rdateOnset.after(onset) && (nextOnset == null ||
                     * rdateOnset.before(nextOnset))) { nextOnset = rdateOnset; }
                     */
                    cacheableOnsets.add(rdateOnset);
                }
            }
        }

        // check recurrence rules for latest applicable onset..
        // include future onsets to determine onset period..
        onsetLimit = offsetDate.plusYears(10);
        for (final var rruleOnset : getRecurrenceOnsets(initialOnset, onsetLimit)) {
            if (!rruleOnset.isAfter(offsetDate) && rruleOnset.isAfter(onset)) {
                onset = rruleOnset;
            }
            cacheableOnsets.add(rruleOnset);
        }

        // cache onsets..
        this.onsetsMillisec = cacheableOnsets.stream().mapToLong(o -> o.toInstant().toEpochMilli()).sorted()
                .toArray();

        return onset;
    }

    /**
     * Expands the RRULEs of this observance from the specified seed up to the specified limit, within a budget
     * shared by all of them: at most {@link #MAX_RECURRENCE_ONSETS} onsets and an estimated
     * {@link #MAX_RECURRENCE_EXPANSION} units of work in total. A rule that would exceed what is left of the work
     * budget, or whose single-period expansion is itself larger than the onset cap, is skipped with a warning, and
     * expansion stops once the onset cap is reached. A real observance is never affected; the limits only apply to
     * crafted definitions, for which the initial onset and any RDATE onsets are still used.
     *
     * @param seed the initial onset of this observance, at its TZOFFSETFROM
     * @param limit the latest onset to generate
     * @return the generated onsets, in the order generated, which may include duplicates where rules overlap
     */
    public final List<OffsetDateTime> getRecurrenceOnsets(final OffsetDateTime seed, final OffsetDateTime limit) {
        final List<OffsetDateTime> onsets = new ArrayList<>();
        long expansion = 0;
        final List<RRule<OffsetDateTime>> rrules = getProperties(RRULE);
        for (RRule<OffsetDateTime> rrule : rrules) {
            if (onsets.size() >= MAX_RECURRENCE_ONSETS) {
                LOG.warn("Observance reached the onset expansion cap of {}; {} RRULE(s) not expanded",
                        MAX_RECURRENCE_ONSETS, rrules.size() - rrules.indexOf(rrule));
                break;
            }
            final var recur = rrule.getRecur();
            // A single period's BY* cross-product is materialised in full inside the recurrence
            // engine before the onset cap can apply, so a rule whose per-period expansion is
            // itself unbounded (e.g. BYYEARDAY x BYHOUR x BYMINUTE x BYSECOND) would exhaust memory
            // regardless of the cap. A real observance has a per-period product of one.
            final long perPeriod = recur.getMaxCandidatesPerPeriod();
            if (perPeriod > MAX_RECURRENCE_ONSETS) {
                LOG.warn("Ignoring observance RRULE with an excessive per-period expansion ({} candidates)",
                        perPeriod);
                continue;
            }
            // The recurrence engine walks every period between the seed and the limit, including the empty
            // ones, so the cost of a rule is bounded by its periods in the window rather than by its onsets.
            final long estimate = estimatePeriods(recur, seed, limit) * Math.max(1, perPeriod);
            if (estimate > MAX_RECURRENCE_EXPANSION - expansion) {
                LOG.warn("Ignoring observance RRULE [{}] that would exceed the expansion limit of {} ({} estimated)",
                        recur, MAX_RECURRENCE_EXPANSION, estimate);
                continue;
            }
            expansion += estimate;
            final List<OffsetDateTime> recurrenceDates = recur.getDates(seed, seed, limit,
                    MAX_RECURRENCE_ONSETS - onsets.size());
            for (final Temporal recurDate : recurrenceDates) {
                onsets.add(OffsetDateTime.from(recurDate));
            }
            if (onsets.size() >= MAX_RECURRENCE_ONSETS) {
                LOG.warn("Observance RRULE reached the onset expansion cap of {}; onsets beyond the cap are omitted",
                        MAX_RECURRENCE_ONSETS);
            }
        }
        return onsets;
    }

    /**
     * Returns an upper bound on the number of recurrence periods of the specified rule from the seed to the limit,
     * saturating rather than overflowing.
     */
    private static long estimatePeriods(final Recur<?> recur, final OffsetDateTime seed, final OffsetDateTime limit) {
        if (!limit.isAfter(seed)) {
            return 1;
        }
        final ChronoUnit unit;
        switch (recur.getFrequency()) {
            case SECONDLY: unit = ChronoUnit.SECONDS; break;
            case MINUTELY: unit = ChronoUnit.MINUTES; break;
            case HOURLY: unit = ChronoUnit.HOURS; break;
            case DAILY: unit = ChronoUnit.DAYS; break;
            case WEEKLY: unit = ChronoUnit.WEEKS; break;
            case MONTHLY: unit = ChronoUnit.MONTHS; break;
            default: unit = ChronoUnit.YEARS; break;
        }
        final long interval = Math.max(1, recur.getInterval());
        try {
            return unit.between(seed, limit) / interval + 2;
        } catch (ArithmeticException e) {
            return Long.MAX_VALUE / MAX_RECURRENCE_ONSETS;
        }
    }

    /**
     * Returns a cached onset for the specified date.
     *
     * @param date
     * @param onsetsMillisec cached onsets in epoch milliseconds, sorted
     * @param offset the offset of every onset (TZOFFSETFROM)
     * @return a cached onset date or null if no cached onset is applicable for the specified date
     */
    private static OffsetDateTime getCachedOnset(final Temporal date, final long[] onsetsMillisec,
                                                 final ZoneOffset offset) {
        int index = Arrays.binarySearch(onsetsMillisec, Instant.from(date).toEpochMilli());
        if (index < 0) {
            index = -index - 2;
        }
        return Instant.ofEpochMilli(onsetsMillisec[index]).atOffset(offset);
    }
}
