package net.fortuna.ical4j.model;

import net.fortuna.ical4j.model.component.Observance;
import net.fortuna.ical4j.model.component.Standard;
import net.fortuna.ical4j.model.component.VTimeZone;
import net.fortuna.ical4j.model.property.DtStart;
import net.fortuna.ical4j.model.property.RDate;
import net.fortuna.ical4j.model.property.RRule;
import net.fortuna.ical4j.model.property.TzOffsetFrom;
import net.fortuna.ical4j.model.property.TzOffsetTo;
import net.fortuna.ical4j.transform.recurrence.Frequency;
import net.fortuna.ical4j.util.CompatibilityHints;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.Temporal;
import java.time.zone.ZoneOffsetTransition;
import java.time.zone.ZoneOffsetTransitionRule;
import java.time.zone.ZoneOffsetTransitionRule.TimeDefinition;
import java.time.zone.ZoneRules;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static net.fortuna.ical4j.model.Property.TZOFFSETFROM;

/**
 * Construct a {@link java.time.zone.ZoneRules} instance from a {@link net.fortuna.ical4j.model.component.VTimeZone}.
 * <p>
 * If an observance of the zone recurs in a Hijri or Coptic calendar (RFC 7529 RSCALE), the coming changes of the zone
 * are only calculated for rules with FREQ=YEARLY, and for about 100 years. After that there are no more changes, not
 * even of a Gregorian summer time in the same zone, and the last offset stays in force.
 */
public class ZoneRulesBuilder {

    private static final Logger LOG = LoggerFactory.getLogger(ZoneRulesBuilder.class);

    /**
     * Upper bound on the transition onsets collected from all the observances of one VTIMEZONE: the historical ones,
     * and those of the {@link #RSCALE_TRANSITION_YEARS} for a zone that recurs in a Hijri or Coptic calendar. Each
     * observance is bounded on its own (see {@link Observance#getRecurrenceOnsets}), but a definition may hold any
     * number of observances, and the transitions are retained in the zone rules. A full-history definition has a
     * few hundred transitions and one written from 1601 (Microsoft Outlook) under a thousand; once this is reached
     * the remaining observances are left out of the explicit transitions.
     */
    static final int MAX_TRANSITION_ONSETS = 10 * Observance.MAX_RECURRENCE_ONSETS;

    /**
     * The number of coming years that have explicit transitions if an observance recurs in a Hijri or Coptic calendar
     * (see {@link RScaleCalendar}). Its onsets are on another Gregorian date every year, which a
     * {@link ZoneOffsetTransitionRule} can't express. After the last transition its offset stays in force.
     * <p>
     * A calendar is rarely asked for dates this far ahead, even for an event that recurs for a lifetime, and with two
     * changes a year these transitions are as many as the few hundred of a full-history definition. An observance
     * that starts in 1601 also stays under {@link Observance#MAX_RECURRENCE_ONSETS} with them.
     */
    static final int RSCALE_TRANSITION_YEARS = 100;

    private @Nullable VTimeZone vTimeZone;

    public ZoneRulesBuilder vTimeZone(VTimeZone vTimeZone) {
        this.vTimeZone = vTimeZone;
        return this;
    }

    /**
     * Build the transitions between successive standard offsets in onset order.
     */
    private List<ZoneOffsetTransition> buildStandardOffsetTransitions(SortedMap<Instant, ZoneOffset> standardOffsets,
                                                                      ZoneOffset initialOffset) {
        List<ZoneOffsetTransition> transitions = new ArrayList<>();
        ZoneOffset previous = initialOffset;
        for (var onset : standardOffsets.entrySet()) {
            ZoneOffset next = onset.getValue();
            if (!next.equals(previous)) {
                // The onset instant uses the prior wall offset, which can differ from the prior standard offset.
                transitions.add(ZoneOffsetTransition.of(LocalDateTime.ofInstant(onset.getKey(), previous), previous, next));
                previous = next;
            }
        }
        return transitions;
    }

    /**
     * Build the wall transitions until now, or for some coming years too, and record the standard offset at each
     * STANDARD onset.
     */
    private List<ZoneOffsetTransition> buildWallOffsetTransitions(List<Observance> observances,
                                                                  Map<Instant, ZoneOffset> standardOffsets,
                                                                  int comingYears) {
        List<ZoneOffsetTransition> transitions = new ArrayList<>();
        // Fixed standard offsets need no history, including fixed zones with a single no-op observance.
        boolean varyingStandardOffset = observances.stream()
                .filter(Standard.class::isInstance)
                .map(obs -> obs.<TzOffsetTo>getRequiredProperty(Property.TZOFFSETTO).getOffset())
                .distinct().limit(2).count() > 1;

        int onsetCount = 0;
        for (Observance observance : observances) {
            if (onsetCount >= MAX_TRANSITION_ONSETS) {
                LOG.warn("VTIMEZONE reached the limit of {} transition onsets; {} observance(s) not included in the "
                        + "historical transitions", MAX_TRANSITION_ONSETS,
                        observances.size() - observances.indexOf(observance));
                break;
            }
            Optional<TzOffsetFrom> offsetFrom = observance.getProperty(TZOFFSETFROM);
            TzOffsetTo offsetTo = observance.getRequiredProperty(Property.TZOFFSETTO);

            if (offsetFrom.isEmpty()) {
                continue;
            }
            final ZoneOffset offset = offsetFrom.get().getOffset();
            final ZoneOffset next = offsetTo.getOffset();
            final boolean wallOffsetChanges = !offset.equals(next);
            final boolean recordStandardOffset = varyingStandardOffset && observance instanceof Standard;
            if (recordStandardOffset || wallOffsetChanges) {
                final DtStart<Temporal> start = observance.getRequiredProperty("DTSTART");
                LocalDateTime startDate;
                if (!(start.getDate() instanceof LocalDateTime)) {
                    if (CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING)) {
                        startDate = LocalDateTime.from(start.getDate());
                    } else {
                        throw new RuntimeException("VTIMEZONE start date must be specified in local time");
                    }
                } else {
                    startDate = (LocalDateTime) start.getDate();
                }
                // other frequencies could exceed the limits below with the coming years, and lose their past..
                final boolean yearly = observance.<RRule<?>>getProperties(Property.RRULE).stream()
                        .allMatch(rrule -> rrule.getRecur().getFrequency() == Frequency.YEARLY);
                LocalDateTime periodEnd = LocalDateTime.now().plusYears(yearly ? comingYears : 0);
                if (periodEnd.isBefore(startDate)) {
                    periodEnd = startDate.plusYears(5);
                }
                final LocalDateTime rangeEnd = periodEnd;

                // Generate onset instances with offset-aware recurrence seeding. The generic
                // Component.calculateRecurrenceSet anchors recurrence on the floating DTSTART, so when
                // an RRULE UNTIL is expressed in UTC (as required for VTIMEZONE) the comparison resolves
                // the floating candidate via TimeZones.getDefault() - making the derived ZoneRules depend
                // on the JVM default zone (e.g. Asia/Tokyo's expired 1948-1951 DST yields +10:00 east of
                // UTC). Seeding getDates with an OffsetDateTime at TZOFFSETFROM makes the UNTIL comparison
                // deterministic, mirroring Observance.getLatestOnset.
                final SortedSet<LocalDateTime> onsets = new TreeSet<>();
                // the initial instance is always a transition onset (also covers non-recurring
                // observances, whose single DTSTART transition must not be dropped - issue #793).
                onsets.add(startDate);

                final OffsetDateTime seed = startDate.atOffset(offset);
                final OffsetDateTime limit = periodEnd.atOffset(offset);
                // Bound the expansion: a real observance recurs yearly, so the window [DTSTART, periodEnd]
                // yields at most a few hundred onsets, while a crafted sub-yearly frequency (e.g.
                // FREQ=HOURLY) with an early DTSTART would otherwise expand to millions from a few
                // hundred bytes of parsed calendar data. The observance applies one budget to all of its
                // RRULEs (Observance.MAX_RECURRENCE_ONSETS, Observance.MAX_RECURRENCE_EXPANSION).
                observance.getRecurrenceOnsets(seed, limit).forEach(d -> onsets.add(d.toLocalDateTime()));
                final List<RDate<LocalDateTime>> rdates = observance.getProperties(Property.RDATE);
                for (RDate<LocalDateTime> rdate : rdates) {
                    // RDATE may carry either date-time values or periods (VALUE=PERIOD); the period
                    // start is the transition onset in the latter case.
                    final Stream<LocalDateTime> rdateOnsets = rdate.getPeriods().isPresent()
                            ? rdate.getPeriods().get().stream().map(p -> LocalDateTime.from(p.getStart()))
                            : rdate.getDates().stream();
                    rdateOnsets.filter(d -> !d.isBefore(startDate)).forEach(d -> {
                        if (!d.isAfter(rangeEnd)) {
                            onsets.add(d);
                        } else if (recordStandardOffset && !wallOffsetChanges) {
                            // An explicit future standard-offset designation need not move the wall clock.
                            standardOffsets.putIfAbsent(d.toInstant(offset), next);
                        }
                    });
                }

                onsetCount += onsets.size();
                for (LocalDateTime onset : onsets) {
                    if (recordStandardOffset) {
                        standardOffsets.putIfAbsent(onset.toInstant(offset), next);
                    }
                    if (wallOffsetChanges) {
                        transitions.add(ZoneOffsetTransition.of(onset, offset, next));
                    }
                }
            }
        }
        return transitions;
    }

    /**
     * Build rules for future DST transitions.
     *
     * @param observances
     * @param standardOffset
     * @return
     * @throws ConstraintViolationException
     */
    private List<ZoneOffsetTransitionRule> buildTransitionRules(List<Observance> observances, ZoneOffset standardOffset) throws ConstraintViolationException {
        List<ZoneOffsetTransitionRule> transitionRules = new ArrayList<>();

        // If every observance that would produce a transition rule below carries an RRULE whose UNTIL is
        // already in the past, the zone has abolished recurring DST (e.g. Asia/Tokyo 1948-1951,
        // Europe/Moscow 2011, America/Costa_Rica 1992). Skip building any future transition rules so
        // historical DST isn't projected forever as a yearly rule.
        //
        // Observances that don't produce a rule (no RRULE, as with a single RDATE or DTSTART; an RRULE
        // without BYMONTH; or no change in offset) have nothing to expire, so they're left out of the
        // check. Counting them as "not expired" kept the expired rule alive whenever one sat beside an
        // RRULE-less observance, which left those zones an hour ahead all or part of every year (#903).
        Instant now = Instant.now();
        boolean allExpired = observances.stream().filter(ZoneRulesBuilder::producesTransitionRule)
                .allMatch(obs -> {
                    RRule<?> rrule = obs.getRequiredProperty(Property.RRULE);
                    return isExpired(rrule.getRecur(), now);
                });
        if (allExpired) {
            return transitionRules;
        }

        for (Observance observance : observances) {
            Optional<RRule<?>> rrule = observance.getProperty(Property.RRULE);
            TzOffsetFrom offsetFrom = observance.getRequiredProperty(Property.TZOFFSETFROM);
            TzOffsetTo offsetTo = observance.getRequiredProperty(Property.TZOFFSETTO);
            DtStart<LocalDateTime> startDate = observance.getRequiredProperty(Property.DTSTART);

            // ignore invalid rules and no-effect transitions (mirrors buildDSTTransitions)
            if (rrule.isPresent() && producesTransitionRule(observance)) {
                var recur = rrule.get().getRecur();
                var recurMonth = java.time.Month.of(recur.getMonthList().get(0).getMonthOfYear());

                // derive the transition day. A BYDAY part may carry an ordinal offset (e.g. -1SU) or
                // a plain weekday (offset 0, in which case BYMONTHDAY pins the day). When neither BYDAY
                // nor BYMONTHDAY is present (e.g. FREQ=YEARLY;BYMONTH=1), fall back to the DTSTART day
                // as a fixed-date transition (null day-of-week).
                int dayOfMonth;
                java.time.DayOfWeek dayOfWeek;
                if (!recur.getDayList().isEmpty()) {
                    int ordinal = recur.getDayList().get(0).getOffset();
                    if (ordinal == 0) {
                        dayOfMonth = recur.getMonthDayList().isEmpty()
                                ? startDate.getDate().getDayOfMonth() : recur.getMonthDayList().get(0);
                    } else {
                        dayOfMonth = dayOfMonthIndicator(ordinal);
                    }
                    dayOfWeek = WeekDay.getDayOfWeek(recur.getDayList().get(0));
                } else if (!recur.getMonthDayList().isEmpty()) {
                    dayOfMonth = recur.getMonthDayList().get(0);
                    dayOfWeek = null;
                } else {
                    dayOfMonth = startDate.getDate().getDayOfMonth();
                    dayOfWeek = null;
                }

                Integer indicator = transitionDayIndicator(recurMonth, dayOfMonth, dayOfWeek);
                if (indicator == null) {
                    LOG.warn("Observance RRULE [{}] names a day that does not occur in {} every year; no future "
                            + "transition rule is built for it", recur, recurMonth);
                    continue;
                }

                var time = LocalTime.from(startDate.getDate());
                boolean endOfDay = false;
                var timeDefinition = TimeDefinition.WALL;
                transitionRules.add(ZoneOffsetTransitionRule.of(recurMonth, indicator, dayOfWeek, time, endOfDay,
                        timeDefinition, standardOffset, offsetFrom.getOffset(), offsetTo.getOffset()));
            }
        }
        //  Note the order of the list is significant!
        transitionRules.sort(Comparator.comparing(ZoneOffsetTransitionRule::getMonth));
        if (!isCycle(transitionRules) && !hasRecurringCounterpart(transitionRules, observances, now)) {
            // Each yearly rule takes over from the previous one, so a lone rule (or rules that don't hand over
            // to each other) would apply its TZOFFSETFROM before every onset, contradicting the observance in
            // force. Without rules the offset of the last explicit transition stays in force.
            LOG.debug("Observance RRULEs do not form a yearly cycle of offsets; no future transition rules are "
                    + "built: {}", transitionRules);
            return new ArrayList<>();
        }
        return transitionRules;
    }

    /**
     * Decides whether a lone transition rule is half of a yearly cycle whose other half recurs but cannot be
     * expressed as a rule (such as an RRULE with BYYEARDAY and no BYMONTH): another observance still recurs and
     * changes to the offset the rule changes from. The lone rule then approximates the cycle better than no rule.
     */
    private static boolean hasRecurringCounterpart(List<ZoneOffsetTransitionRule> transitionRules,
                                                   List<Observance> observances, Instant now) {
        if (transitionRules.size() != 1) {
            return false;
        }
        var rule = transitionRules.get(0);
        return observances.stream().anyMatch(obs -> {
            Optional<RRule<?>> rrule = obs.getProperty(Property.RRULE);
            Optional<TzOffsetTo> offsetTo = obs.getProperty(Property.TZOFFSETTO);
            if (rrule.isEmpty() || offsetTo.isEmpty() || producesTransitionRule(obs)) {
                return false;
            }
            return !isExpired(rrule.get().getRecur(), now)
                    && offsetTo.get().getOffset().equals(rule.getOffsetBefore());
        });
    }

    /**
     * Decides whether yearly transition rules, in month order, form a cycle: each rule changes from the offset
     * that the previous rule (wrapping around the year) changes to.
     */
    private static boolean isCycle(List<ZoneOffsetTransitionRule> transitionRules) {
        if (transitionRules.isEmpty()) {
            return true;
        }
        if (transitionRules.size() < 2) {
            return false;
        }
        for (int i = 0; i < transitionRules.size(); i++) {
            var previous = transitionRules.get((i + transitionRules.size() - 1) % transitionRules.size());
            if (!transitionRules.get(i).getOffsetBefore().equals(previous.getOffsetAfter())) {
                return false;
            }
        }
        return true;
    }

    /**
     * Decides whether an observance yields a yearly {@link ZoneOffsetTransitionRule} in
     * {@link #buildTransitionRules}: it needs an RRULE with a BYMONTH, which is a month of the Gregorian calendar,
     * and an actual change of offset.
     * Missing offset properties are treated as "no rule" rather than raising an error here; the rule
     * builder still reports them when it reads the observance.
     *
     * @param observance a STANDARD or DAYLIGHT observance
     * @return true if the observance contributes a transition rule, otherwise false
     */
    private static boolean producesTransitionRule(Observance observance) {
        Optional<RRule<?>> rrule = observance.getProperty(Property.RRULE);
        Optional<TzOffsetFrom> offsetFrom = observance.getProperty(Property.TZOFFSETFROM);
        Optional<TzOffsetTo> offsetTo = observance.getProperty(Property.TZOFFSETTO);
        return rrule.isPresent() && !rrule.get().getRecur().getMonthList().isEmpty()
                && !isCalculatedInRScale(rrule.get().getRecur())
                && offsetFrom.isPresent() && offsetTo.isPresent()
                && !offsetFrom.get().getOffset().equals(offsetTo.get().getOffset());
    }

    /**
     * Decides whether the months and days of a rule are those of a Hijri or Coptic calendar.
     */
    private static boolean isCalculatedInRScale(Recur<?> recur) {
        return RScaleCalendar.of(recur.getRScale()) != null;
    }

    private static boolean isExpired(Recur<?> recur, Instant now) {
        final Temporal until = recur.getUntil();
        return until != null && TemporalComparator.INSTANCE.compare(now, until) > 0;
    }

    /**
     * Translates an RFC5545 BYDAY ordinal (the {@code 2} in {@code 2SU}) to the day-of-month
     * indicator expected by {@link ZoneOffsetTransitionRule#of}.
     * <p>
     * When that factory is given a non-null day-of-week the indicator is not an ordinal. A positive
     * value selects the first matching weekday on or after that day-of-month; a negative value is
     * counted back from the end of the month, where {@code -1} is the last day, and selects the last
     * matching weekday on or before it. Passing the ordinal through unchanged therefore reads
     * {@code 2SU} as "the first Sunday on or after the 2nd", which can be a week early.
     * <p>
     * The nth weekday from the start of a month always falls within {@code [(n-1)*7+1, (n-1)*7+7]},
     * so anchoring at {@code (n-1)*7+1} selects exactly the nth. By symmetry the nth weekday from the
     * end always falls within the seven days ending at {@code -((n-1)*7+1)}, so anchoring there
     * selects exactly the nth from the end. {@code -1} maps to itself, which is why zones using
     * {@code -1SU} were unaffected.
     * <p>
     * Ordinals past the fourth week ({@code 5SU}, {@code -5SU}) are clamped to {@code 28} and
     * {@code -28}, days that exist in every month, including a 28-day February, so
     * {@link ZoneOffsetTransitionRule#createTransition} never throws. When the month has a fifth such
     * weekday these anchors select it exactly. When it does not, the result is an approximation: it
     * falls on the fourth weekday or in the adjacent month (for example {@code 5SU} in February 2026
     * resolves to 1 March).
     *
     * @param ordinal a non-zero BYDAY ordinal
     * @return the equivalent day-of-month indicator
     */
    /**
     * Translates a day of the month (from BYMONTHDAY or the DTSTART day) to a day-of-month indicator
     * that {@link ZoneOffsetTransitionRule} can resolve in every year. The rule creates each year's
     * transition with {@code LocalDate.of}, so a positive indicator past the shortest length of the
     * month (February 30, June 31, or February 29 in a common year) throws {@code DateTimeException}
     * for every instant after the last explicit transition, and {@code of} rejects an indicator below
     * {@code -28}.
     * <p>
     * With a day-of-week the day is an anchor, so one past the shortest length of the month is counted
     * back from the end instead, and one below {@code -28} is counted from the start. A fixed date
     * (no day-of-week) that does not occur in the month every year means the RRULE does not fire in
     * those years (RFC 5545 ignores invalid dates), which a yearly rule cannot express.
     *
     * @param month the month of the transition
     * @param dayOfMonth a day of the month, counted back from the end of the month if negative
     * @param dayOfWeek the day-of-week of the transition, or null for a fixed date
     * @return an indicator for {@link ZoneOffsetTransitionRule#of}, or null if a fixed date does not
     * occur in the month every year
     */
    static @Nullable Integer transitionDayIndicator(java.time.Month month, int dayOfMonth,
                                                    java.time.@Nullable DayOfWeek dayOfWeek) {
        int minLength = month.minLength();
        int maxLength = month.maxLength();
        if (dayOfMonth == 0) {
            return null;
        }
        if (dayOfWeek != null) {
            if (dayOfMonth > minLength) {
                return Math.min(-1, Math.max(-28, dayOfMonth - maxLength - 1));
            } else if (dayOfMonth < -28) {
                return Math.max(1, minLength + 1 + dayOfMonth);
            }
            return dayOfMonth;
        }
        if (Math.abs(dayOfMonth) > minLength) {
            return null;
        }
        // a fixed-length month counts a day below -28 (e.g. -30 in a 31-day month) from the start
        return dayOfMonth < -28 ? maxLength + 1 + dayOfMonth : dayOfMonth;
    }

    private static int dayOfMonthIndicator(int ordinal) {
        int indicator = ordinal > 0 ? (ordinal - 1) * 7 + 1 : (ordinal + 1) * 7 - 1;
        // past the fourth week (5SU, -5SU) clamp to +-28: -28 is the lowest indicator
        // ZoneOffsetTransitionRule accepts, and 29 would not exist in a 28-day February
        return Math.max(-28, Math.min(28, indicator));
    }

    public ZoneRules build() throws ConstraintViolationException {
        final VTimeZone timeZone = Objects.requireNonNull(vTimeZone, "vTimeZone");
        var now = Instant.now();
        var currentStandard = VTimeZone.getApplicableObservance(now,
                timeZone.getComponents(Observance.STANDARD));

        var currentDaylight = VTimeZone.getApplicableObservance(now,
                timeZone.getComponents(Observance.DAYLIGHT));

        // if no standard time use daylight time..
        if (currentStandard == null) {
            currentStandard = currentDaylight;
        }
        // if every observance starts in the future, the earliest is the first in force..
        if (currentStandard == null) {
            currentStandard = timeZone.getObservances().stream()
                    .min(Comparator.comparing(obs -> obs.<DtStart<?>>getRequiredProperty(Property.DTSTART).getDate(),
                            TemporalComparator.INSTANCE))
                    .orElseThrow(() -> new IllegalArgumentException("VTIMEZONE has no observances"));
        }

        TzOffsetFrom offsetFrom = currentStandard.getRequiredProperty(Property.TZOFFSETFROM);
        TzOffsetTo offsetTo = currentStandard.getRequiredProperty(Property.TZOFFSETTO);

        var standardOffset = offsetTo.getOffset();
        var wallOffset = offsetTo.getOffset();

        // yearly rules can't be combined with onsets that move through the Gregorian year..
        final boolean recursInRScale = timeZone.getObservances().stream()
                .flatMap(obs -> obs.<RRule<?>>getProperties(Property.RRULE).stream()).map(RRule::getRecur)
                .anyMatch(recur -> isCalculatedInRScale(recur) && !isExpired(recur, now));

        var standardOffsets = new TreeMap<Instant, ZoneOffset>();
        List<ZoneOffsetTransition> offsetTransitions =
                buildWallOffsetTransitions(timeZone.getObservances(), standardOffsets,
                        recursInRScale ? RSCALE_TRANSITION_YEARS : 0);
        Collections.sort(offsetTransitions);
        // one transition per instant: the first observance applies, as in VTimeZone.getApplicableObservance..
        final Set<Instant> instants = new HashSet<>();
        offsetTransitions.removeIf(transition -> !instants.add(transition.getInstant()));
        ZoneOffset initialStandardOffset = standardOffsets.isEmpty()
                ? standardOffset : standardOffsets.firstEntry().getValue();
        if (!offsetTransitions.isEmpty()) {
            // Before the first transition the offset is the one it changes from (usually local mean time), and
            // the standard offset is that wall offset until the first standard offset takes effect.
            var first = offsetTransitions.get(0);
            wallOffset = first.getOffsetBefore();
            if (standardOffsets.isEmpty() || first.getInstant().isBefore(standardOffsets.firstKey())) {
                standardOffsets.put(first.getInstant(), initialStandardOffset);
            }
            initialStandardOffset = wallOffset;
        }
        List<ZoneOffsetTransition> standardOffsetTransitions =
                buildStandardOffsetTransitions(standardOffsets, initialStandardOffset);

        // only create transition rules from the latest definitions..
        // NOTE: order of transition rules is significant.. if currently in DST next transition should be
        // to standard time..
        List<Observance> latestObservances = new ArrayList<>();
        if (Objects.equals(timeZone.getApplicableObservance(now), currentDaylight)) {
            latestObservances.add(currentStandard);
            latestObservances.add(currentDaylight);
        } else {
            latestObservances.add(currentDaylight);
            latestObservances.add(currentStandard);
        }
        latestObservances = latestObservances.stream().filter(Objects::nonNull).collect(Collectors.toList());

        List<ZoneOffsetTransitionRule> transitionRules = recursInRScale ? new ArrayList<>()
                : buildTransitionRules(latestObservances, standardOffset);

        return ZoneRules.of(initialStandardOffset, wallOffset, standardOffsetTransitions, offsetTransitions, transitionRules);
    }
}
