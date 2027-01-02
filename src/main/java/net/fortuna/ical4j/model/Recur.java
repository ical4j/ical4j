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

import net.fortuna.ical4j.transform.recurrence.*;
import net.fortuna.ical4j.util.CompatibilityHints;
import net.fortuna.ical4j.util.Configurator;
import net.fortuna.ical4j.util.Enums;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.threeten.extra.chrono.CopticChronology;

import java.io.IOException;
import java.io.Serializable;
import java.time.DayOfWeek;
import java.time.ZonedDateTime;
import java.time.chrono.Chronology;
import java.time.chrono.IsoChronology;
import java.time.temporal.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/**
 * $Id$ [18-Apr-2004]
 *
 * <pre>
 *     3.3.10.  Recurrence Rule
 *
 *    Value Name:  RECUR
 *
 *    Purpose:  This value type is used to identify properties that contain
 *       a recurrence rule specification.
 *
 *    Format Definition:  This value type is defined by the following
 *       notation:
 *
 *        recur           = recur-rule-part *( ";" recur-rule-part )
 *                        ;
 *                        ; The rule parts are not ordered in any
 *                        ; particular sequence.
 *                        ;
 *                        ; The FREQ rule part is REQUIRED,
 *                        ; but MUST NOT occur more than once.
 *                        ;
 *                        ; The UNTIL or COUNT rule parts are OPTIONAL,
 *                        ; but they MUST NOT occur in the same 'recur'.
 *                        ;
 *
 *                        ; The other rule parts are OPTIONAL,
 *                        ; but MUST NOT occur more than once.
 *
 *        recur-rule-part = ( "FREQ" "=" freq )
 *                        / ( "UNTIL" "=" enddate )
 *                        / ( "COUNT" "=" 1*DIGIT )
 *                        / ( "INTERVAL" "=" 1*DIGIT )
 *                        / ( "BYSECOND" "=" byseclist )
 *                        / ( "BYMINUTE" "=" byminlist )
 *                        / ( "BYHOUR" "=" byhrlist )
 *                        / ( "BYDAY" "=" bywdaylist )
 *                        / ( "BYMONTHDAY" "=" bymodaylist )
 *                        / ( "BYYEARDAY" "=" byyrdaylist )
 *                        / ( "BYWEEKNO" "=" bywknolist )
 *                        / ( "BYMONTH" "=" bymolist )
 *                        / ( "BYSETPOS" "=" bysplist )
 *                        / ( "WKST" "=" weekday )
 *
 *        freq        = "SECONDLY" / "MINUTELY" / "HOURLY" / "DAILY"
 *                    / "WEEKLY" / "MONTHLY" / "YEARLY"
 *
 *        enddate     = date / date-time
 *
 *        byseclist   = ( seconds *("," seconds) )
 *
 *        seconds     = 1*2DIGIT       ;0 to 60
 *
 *        byminlist   = ( minutes *("," minutes) )
 *
 *        minutes     = 1*2DIGIT       ;0 to 59
 *
 *        byhrlist    = ( hour *("," hour) )
 *
 *        hour        = 1*2DIGIT       ;0 to 23
 *
 *        bywdaylist  = ( weekdaynum *("," weekdaynum) )
 *
 *        weekdaynum  = [[plus / minus] ordwk] weekday
 *
 *        plus        = "+"
 *
 *        minus       = "-"
 *
 *        ordwk       = 1*2DIGIT       ;1 to 53
 *
 *        weekday     = "SU" / "MO" / "TU" / "WE" / "TH" / "FR" / "SA"
 *        ;Corresponding to SUNDAY, MONDAY, TUESDAY, WEDNESDAY, THURSDAY,
 *        ;FRIDAY, and SATURDAY days of the week.
 *
 *        bymodaylist = ( monthdaynum *("," monthdaynum) )
 *
 *        monthdaynum = [plus / minus] ordmoday
 *
 *        ordmoday    = 1*2DIGIT       ;1 to 31
 *
 *        byyrdaylist = ( yeardaynum *("," yeardaynum) )
 *
 *        yeardaynum  = [plus / minus] ordyrday
 *
 *        ordyrday    = 1*3DIGIT      ;1 to 366
 *
 *        bywknolist  = ( weeknum *("," weeknum) )
 *
 *        weeknum     = [plus / minus] ordwk
 *
 *        bymolist    = ( monthnum *("," monthnum) )
 *
 *        monthnum    = 1*2DIGIT       ;1 to 12
 *
 *        bysplist    = ( setposday *("," setposday) )
 *
 *        setposday   = yeardaynum
 * </pre>
 *
 * @author Ben Fortuna
 * @version 2.0
 */
public class Recur<T extends Temporal> implements Serializable {

    private static final long serialVersionUID = -7333226591784095142L;

    private static final String FREQ = "FREQ";

    private static final String UNTIL = "UNTIL";

    private static final String COUNT = "COUNT";

    private static final String INTERVAL = "INTERVAL";

    private static final String BYSECOND = "BYSECOND";

    private static final String BYMINUTE = "BYMINUTE";

    private static final String BYHOUR = "BYHOUR";

    private static final String BYDAY = "BYDAY";

    private static final String BYMONTHDAY = "BYMONTHDAY";

    private static final String BYYEARDAY = "BYYEARDAY";

    private static final String BYWEEKNO = "BYWEEKNO";

    private static final String BYMONTH = "BYMONTH";

    private static final String BYSETPOS = "BYSETPOS";

    private static final String WKST = "WKST";

    private static final String RSCALE = "RSCALE";

    private static final String SKIP = "SKIP";

    /**
     * The values of the RSCALE rule part (RFC 7529 section 4.1).
     * <p>A rule with one of the Hijri (ISLAMIC) values or {@link #COPTIC} is calculated in that calendar. The other
     * values are accepted, but their rules are calculated in the ISO calendar.</p>
     */
    public enum RScale {

        JAPANESE("Japanese"),
        BUDDHIST("ThaiBuddhist"),
        ROC("Minguo"),

        /**
         * The Hijri calendar, which is the Umm al-Qura calendar of Saudi Arabia as in java.time.
         * <p>Its months are calculated in advance, so a date can differ by a day or more from a calendar that
         * follows a local sighting of the moon. Outside the years AH 1300 to 1600 (1882 to 2174), which it has data
         * for, rules use the {@link #ISLAMIC_CIVIL} calendar.</p>
         */
        ISLAMIC("islamic"),

        ISO8601("ISO"),

        CHINESE("ISO"),
        ETHIOPIC("Ethiopic"),
        HEBREW("ISO"),
        GREGORIAN("ISO"),

        /**
         * The Umm al-Qura calendar of Saudi Arabia, as {@link #ISLAMIC}.
         * <p>Its months are calculated in advance, so a date can differ by a day or more from a calendar that
         * follows a local sighting of the moon. Outside the years AH 1300 to 1600 (1882 to 2174), which it has data
         * for, rules use the {@link #ISLAMIC_CIVIL} calendar.</p>
         */
        ISLAMIC_UMALQURA("Hijrah-umalqura"),

        /**
         * The arithmetic (tabular) Hijri calendar, with 11 leap years in every 30 and the civil epoch, Friday 16 July
         * 622 in the Julian calendar. A rule can also name it ISLAMICC, which is written as ISLAMIC-CIVIL.
         * <p>It is calculated, so a date can differ by a day or more from {@link #ISLAMIC_UMALQURA} and from a
         * local sighting of the moon. java.time has no chronology for it: {@link #getChronology()} names the one
         * with the same ranges of months and days.</p>
         */
        ISLAMIC_CIVIL("Hijrah-umalqura"),

        /**
         * The arithmetic (tabular) Hijri calendar as {@link #ISLAMIC_CIVIL}, but with the astronomical epoch,
         * Thursday 15 July 622 in the Julian calendar, so that every date is a day earlier.
         * <p>It is calculated, so a date can differ by a day or more from {@link #ISLAMIC_UMALQURA} and from a
         * local sighting of the moon. java.time has no chronology for it: {@link #getChronology()} names the one
         * with the same ranges of months and days.</p>
         */
        ISLAMIC_TBLA("Hijrah-umalqura"),

        /**
         * The Coptic calendar, with twelve months of 30 days and a thirteenth of 5 days, or 6 in a leap year.
         */
        COPTIC("Coptic");

        private final String chronology;

        RScale(String chronology) {
            this.chronology = chronology;
        }

        public String getChronology() {
            return chronology;
        }

        /**
         * The ranges of the rule parts, which are those of the chronology. The Coptic one isn't part of java.time,
         * which would look for it with the context class loader of the thread. The Hijri one reads the data of the Umm
         * al-Qura calendar for any range, which the other Hijri calendars do without.
         */
        private Function<ChronoField, ValueRange> ranges() {
            switch (this) {
                case ISLAMIC_CIVIL:
                case ISLAMIC_TBLA: return RScale::tabularHijriRange;
                case COPTIC: return CopticChronology.INSTANCE::range;
                default: return Chronology.of(chronology)::range;
            }
        }

        private static ValueRange tabularHijriRange(ChronoField field) {
            switch (field) {
                case DAY_OF_MONTH: return ValueRange.of(1, 1, 29, 30);
                case DAY_OF_YEAR: return ValueRange.of(1, 355);
                default: return field.range();
            }
        }

        /**
         * @return the value in a recurrence rule, such as ISLAMIC-CIVIL
         */
        @Override
        public String toString() {
            return name().replace('_', '-');
        }

        private static RScale parse(final String value) {
            final RScale rscale = find(value);
            if (rscale == null) {
                throw new IllegalArgumentException("Invalid value " + value + " for " + RSCALE);
            }
            return rscale;
        }

        private static @Nullable RScale find(final String value) {
            for (RScale rscale : values()) {
                if (rscale.toString().equalsIgnoreCase(value)) {
                    return rscale;
                }
            }
            // the deprecated CLDR name, which is treated as the calendar it is an alias of (RFC 7529 section 5)
            return "ISLAMICC".equalsIgnoreCase(value) ? ISLAMIC_CIVIL : null;
        }
    }

    public enum Skip {
        OMIT, BACKWARD, FORWARD
    }

    /**
     * Second frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String SECONDLY = "SECONDLY";

    /**
     * Minute frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String MINUTELY = "MINUTELY";

    /**
     * Hour frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String HOURLY = "HOURLY";

    /**
     * Day frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String DAILY = "DAILY";

    /**
     * Week frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String WEEKLY = "WEEKLY";

    /**
     * Month frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String MONTHLY = "MONTHLY";

    /**
     * Year frequency resolution.
     * @deprecated use {@link Frequency} instead.
     */
    @Deprecated
    public static final String YEARLY = "YEARLY";

    /**
     * When calculating dates matching this recur ({@code getDates()} or {@code getNextDate}),
     * this property defines the maximum number of attempt to find a matching date by
     * incrementing the seed.
     * <p>The default value is 1000. A value of -1 corresponds to no maximum.</p>
     */
    public static final String KEY_MAX_INCREMENT_COUNT = "net.fortuna.ical4j.recur.maxincrementcount";

    private final int maxIncrementCount = Configurator.getIntProperty(KEY_MAX_INCREMENT_COUNT).orElse(1_000);

    /**
     * When calculating dates matching this recur ({@code getDates()} or {@code getNextDate}), this property defines
     * the most candidates the BY* rule parts may expand one recurrence period to. Each part multiplies the candidates
     * of the parts before it, so a rule of a few hundred bytes could otherwise build tens of millions of dates for a
     * single period (GHSA-jxfm-j6rg-c6rr). A rule that would exceed it throws {@link IllegalArgumentException}.
     * <p>The default value is {@value #DEFAULT_MAX_CANDIDATES}. A value less than 1 corresponds to no maximum.</p>
     */
    public static final String KEY_MAX_CANDIDATES = "net.fortuna.ical4j.recur.maxcandidates";

    /**
     * The default for {@link #KEY_MAX_CANDIDATES}: every second of a day, for example, is 86,400 candidates.
     */
    public static final int DEFAULT_MAX_CANDIDATES = 100_000;

    private transient int maxCandidates = DEFAULT_MAX_CANDIDATES;

    // the most candidates each BY* part makes of one candidate, for this rule's frequency (see initRules)..
    private transient long monthExpansion = 1;
    private transient long weekNoExpansion = 1;
    private transient long yearDayExpansion = 1;
    private transient long monthDayExpansion = 1;
    private transient long dayExpansion = 1;
    private transient long hourExpansion = 1;
    private transient long minuteExpansion = 1;
    private transient long secondExpansion = 1;

    // the BY* values that skipExcludedHours compares candidates with, without duplicates (see initRules)..
    private transient @Nullable Set<Integer> limitHours;
    private transient @Nullable Set<Integer> limitMinutes;
    private transient @Nullable Set<Integer> limitMonths;
    private transient @Nullable Set<DayOfWeek> limitDays;

    private transient Logger log = LoggerFactory.getLogger(Recur.class);

    private static final Comparator<Temporal> CANDIDATE_SORTER = TemporalComparator.INSTANCE;

    private static final List<Month> ALL_MONTHS = IntStream.rangeClosed(1, 12).mapToObj(Month::valueOf)
            .collect(Collectors.toUnmodifiableList());

    private static final List<WeekDay> ALL_DAYS = List.of(WeekDay.MO, WeekDay.TU, WeekDay.WE, WeekDay.TH, WeekDay.FR,
            WeekDay.SA, WeekDay.SU);

    private Frequency frequency;

    private @Nullable Skip skip;

    private @Nullable TemporalAdapter<T> until;

    private @Nullable RScale rscale;

    private @Nullable Integer count;

    private @Nullable Integer interval;

    private List<Integer> secondList = new NumberList(ChronoField.SECOND_OF_MINUTE.range(), false);

    private List<Integer> minuteList = new NumberList(ChronoField.MINUTE_OF_HOUR.range(), false);

    private List<Integer> hourList = new NumberList(ChronoField.HOUR_OF_DAY.range(), false);

    private final List<WeekDay> dayList = new WeekDayList();

    private List<Integer> monthDayList = new NumberList(ChronoField.DAY_OF_MONTH.range(), true);

    private List<Integer> yearDayList = new NumberList(ChronoField.DAY_OF_YEAR.range(), true);

    private List<Integer> weekNoList = new NumberList(WeekFields.ISO.weekOfWeekBasedYear().range(), true);

    private List<Month> monthList = new MonthList(ChronoField.MONTH_OF_YEAR.range());

    private List<Integer> setPosList = new NumberList(ChronoField.DAY_OF_YEAR.range(), true);

    private @Nullable WeekDay weekStartDay;

    private final Map<String, String> experimentalValues = new HashMap<String, String>();

    // Temporal field we increment based on frequency.
    private TemporalUnit calIncField;

    private transient @Nullable ByMonthRule<T> monthRule;
    private transient @Nullable ByWeekNoRule<T> weekNoRule;
    private transient @Nullable ByDayRule<T> weekNoDaysRule;
    private transient @Nullable ByYearDayRule<T> yearDayRule;
    private transient @Nullable ByMonthRule<T> monthLimitRule;
    private transient @Nullable ByMonthDayRule<T> monthDayRule;
    private transient @Nullable ByDayRule<T> dayRule;
    private transient @Nullable ByHourRule<T> hourRule;
    private transient @Nullable ByMinuteRule<T> minuteRule;
    private transient @Nullable BySecondRule<T> secondRule;
    private transient @Nullable BySetPosRule<T> setPosRule;

    // selects the days instead of the rules above if RSCALE is a calendar that rules are calculated in..
    private transient @Nullable RScalePeriods<T> rscalePeriods;

    /**
     * Default constructor.
     */
    @SuppressWarnings("NullAway.Init") // frequency and calIncField are set by Builder.build()
    private Recur() {
    }

    /**
     * Constructs a new instance from the specified string value.
     *
     * @param aValue a string representation of a recurrence.
     */
    public Recur(final String aValue) {
        this(aValue, CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING));
    }

    /**
     * Constructs a new recurrence from the specified string value.
     * @param aValue a string representation of a recurrence.
     * @param experimentalTokensAllowed allow unrecognised tokens in the recurrence
     */
    public Recur(final String aValue, boolean experimentalTokensAllowed) {
        final List<String> tokenList = Arrays.asList(aValue.split("[;=]"));
        var ranges = initialRanges(tokenList);
        Iterator<String> tokens = tokenList.iterator();
        while (tokens.hasNext()) {
            final var token = tokens.next();
            if (FREQ.equalsIgnoreCase(token)) {
                frequency = Enums.parse(Frequency.class, nextToken(tokens, token), token);
            } else if (SKIP.equalsIgnoreCase(token)) {
                skip = Enums.parse(Skip.class, nextToken(tokens, token), token);
            } else if (RSCALE.equalsIgnoreCase(token)) {
                rscale = RScale.parse(nextToken(tokens, token));
                ranges = rscale.ranges();
            } else if (UNTIL.equalsIgnoreCase(token)) {
                final String untilString = nextToken(tokens, token);
                until = TemporalAdapter.parse(untilString);
            } else if (COUNT.equalsIgnoreCase(token)) {
                count = Integer.parseInt(nextToken(tokens, token));
            } else if (INTERVAL.equalsIgnoreCase(token)) {
                interval = Integer.parseInt(nextToken(tokens, token));
            } else if (BYSECOND.equalsIgnoreCase(token)) {
                secondList = new NumberList(nextToken(tokens, token), ranges.apply(ChronoField.SECOND_OF_MINUTE), false);
            } else if (BYMINUTE.equalsIgnoreCase(token)) {
                minuteList = new NumberList(nextToken(tokens, token), ranges.apply(ChronoField.MINUTE_OF_HOUR), false);
            } else if (BYHOUR.equalsIgnoreCase(token)) {
                hourList = new NumberList(nextToken(tokens, token), ranges.apply(ChronoField.HOUR_OF_DAY), false);
            } else if (BYDAY.equalsIgnoreCase(token)) {
                dayList.addAll(new WeekDayList(nextToken(tokens, token)));
            } else if (BYMONTHDAY.equalsIgnoreCase(token)) {
                monthDayList = new NumberList(nextToken(tokens, token), ranges.apply(ChronoField.DAY_OF_MONTH), true);
            } else if (BYYEARDAY.equalsIgnoreCase(token)) {
                yearDayList = new NumberList(nextToken(tokens, token), ranges.apply(ChronoField.DAY_OF_YEAR), true);
            } else if (BYWEEKNO.equalsIgnoreCase(token)) {
                weekNoList = new NumberList(nextToken(tokens, token), weekNoRange(ranges), true);
            } else if (BYMONTH.equalsIgnoreCase(token)) {
                monthList = new MonthList(nextToken(tokens, token), ranges.apply(ChronoField.MONTH_OF_YEAR));
            } else if (BYSETPOS.equalsIgnoreCase(token)) {
                setPosList = new NumberList(nextToken(tokens, token), ranges.apply(ChronoField.DAY_OF_YEAR), true);
            } else if (WKST.equalsIgnoreCase(token)) {
                weekStartDay = WeekDay.getWeekDay(Enums.parse(WeekDay.Day.class, nextToken(tokens, token), token));
            } else {
                if (experimentalTokensAllowed) {
                    // assume experimental value..
                    experimentalValues.put(token, nextToken(tokens, token));
                } else {
                    throw new IllegalArgumentException(String.format("Invalid recurrence rule part: %s=%s",
                            token, nextToken(tokens, token)));
                }
            }
        }
        validateFrequency();
    }

    /**
     * The ranges of the parts before RSCALE, which can come after the parts it applies to, such as BYMONTH=13. Only
     * the calendars that rules are calculated in are looked for.
     */
    private static Function<ChronoField, ValueRange> initialRanges(final List<String> tokens) {
        for (int i = 0; i < tokens.size() - 1; i += 2) {
            if (RSCALE.equalsIgnoreCase(tokens.get(i))) {
                final RScale rscale = RScale.find(tokens.get(i + 1));
                if (rscale != null && RScaleCalendar.of(rscale) != null) {
                    return rscale.ranges();
                }
            }
        }
        return Chronology.ofLocale(Locale.getDefault())::range;
    }

    private String nextToken(Iterator<String> tokens, String lastToken) {
        try {
            return tokens.next();
        } catch (NoSuchElementException e) {
            throw new IllegalArgumentException("Missing expected token, last token: " + lastToken);
        }
    }

    /**
     * @param frequency a recurrence frequency string
     * @param until     maximum recurrence date
     */
    @Deprecated
    public Recur(final String frequency, final T until) {
        this(Enums.parse(Frequency.class, frequency,FREQ), until);
    }

    public Recur(final Frequency frequency) {
        this.frequency = frequency;
        validateFrequency();
    }

    /**
     * @param frequency a recurrence frequency string
     * @param until     maximum recurrence date
     */
    public Recur(final Frequency frequency, final T until) {
        this.frequency = frequency;
        this.until = new TemporalAdapter<T>(until);
        validateFrequency();
    }

    /**
     * @param frequency a recurrence frequency string
     * @param count     maximum recurrence count
     */
    @Deprecated
    public Recur(final String frequency, final int count) {
        this(Enums.parse(Frequency.class, frequency, FREQ), count);
    }

    /**
     * @param frequency a recurrence frequency string
     * @param count     maximum recurrence count
     */
    public Recur(final Frequency frequency, final int count) {
        this.frequency = frequency;
        this.count = count;
        validateFrequency();
    }

    private Frequency deriveFilterType() {
        // BYDAY limits a DAILY, HOURLY, MINUTELY or SECONDLY rule, whatever other parts it has (RFC 5545 §3.3.10)
        if (frequency == Frequency.DAILY || isSubDaily() || !getYearDayList().isEmpty()
                || !getMonthDayList().isEmpty()) {
            return Frequency.DAILY;
        } else if (frequency == Frequency.WEEKLY || !getWeekNoList().isEmpty()) {
            return Frequency.WEEKLY;
        } else if (frequency == Frequency.MONTHLY || !getMonthList().isEmpty()) {
            return Frequency.MONTHLY;
        } else {
            return frequency;
        }
    }

    /**
     * Accessor for the configured BYDAY list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the dayList.
     */
    public final List<WeekDay> getDayList() {
        return dayList;
    }

    /**
     * Accessor for the configured BYHOUR list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the hourList.
     */
    public final List<Integer> getHourList() {
        return hourList;
    }

    /**
     * Accessor for the configured BYMINUTE list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the minuteList.
     */
    public final List<Integer> getMinuteList() {
        return minuteList;
    }

    /**
     * Accessor for the configured BYMONTHDAY list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the monthDayList.
     */
    public final List<Integer> getMonthDayList() {
        return monthDayList;
    }

    /**
     * Accessor for the configured BYMONTH list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the monthList.
     */
    public final List<Month> getMonthList() {
        return monthList;
    }

    /**
     * Accessor for the configured BYSECOND list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the secondList.
     */
    public final List<Integer> getSecondList() {
        return secondList;
    }

    /**
     * Accessor for the configured BYSETPOS list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the setPosList.
     */
    public final List<Integer> getSetPosList() {
        return setPosList;
    }

    /**
     * Accessor for the configured BYWEEKNO list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the weekNoList.
     */
    public final List<Integer> getWeekNoList() {
        return weekNoList;
    }

    /**
     * Accessor for the configured BYYEARDAY list.
     * NOTE: Any changes to the returned list will have no effect on the recurrence rule processing.
     *
     * @return Returns the yearDayList.
     */
    public final List<Integer> getYearDayList() {
        return yearDayList;
    }

    /**
     * Returns a conservative upper bound on the number of candidate instances this rule can generate
     * within a single increment period (the span between two successive seed increments), before any
     * BYSETPOS filtering is applied. It is the product of the sizes of BYMONTH, BYWEEKNO, BYYEARDAY,
     * BYMONTHDAY, BYDAY, BYHOUR, BYMINUTE and BYSECOND, where an absent or single-valued part
     * contributes a factor of one. BYSETPOS only reduces the set, so it is excluded.
     * <p>
     * Every one of those eight parts is counted as a multiplier regardless of the rule's FREQ, even
     * though for a given FREQ some of them limit rather than expand the candidate set (BYMONTH with
     * FREQ=DAILY, or BYHOUR with FREQ=SECONDLY, for example). Counting a limiting part as a
     * multiplier can only overstate the result, so the value remains a valid upper bound; it is not
     * an estimate of the candidate count, and for most rules it will be larger than the number of
     * candidates actually generated.
     * <p>
     * {@link #getCandidates} materialises a whole period's candidate list before the per-instance
     * count limit of {@code getDates} is applied, so a caller that expands an untrusted rule over a
     * fixed window can use this to reject a rule whose single-period cross-product would be
     * unreasonably large (e.g.
     * {@code FREQ=YEARLY;BYYEARDAY=1,...,366;BYHOUR=0,...,23;BYMINUTE=0,...,59;BYSECOND=0,...,59}),
     * independently of how many instances the window would ultimately yield.
     *
     * @return the per-period candidate upper bound, saturating at {@link Long#MAX_VALUE}
     */
    public final long getMaxCandidatesPerPeriod() {
        long product = 1;
        final int[] sizes = {monthList.size(), weekNoList.size(), yearDayList.size(), monthDayList.size(),
                dayList.size(), hourList.size(), minuteList.size(), secondList.size()};
        for (final int size : sizes) {
            if (size > 1) {
                if (product > Long.MAX_VALUE / size) {
                    return Long.MAX_VALUE;
                }
                product *= size;
            }
        }
        return product;
    }

    /**
     * @return Returns the count or -1 if the rule does not have a count.
     */
    public final int getCount() {
        return Optional.ofNullable(count).orElse(-1);
    }

    /**
     * @return Returns the experimentalValues.
     */
    public final Map<String, String> getExperimentalValues() {
        return experimentalValues;
    }

    /**
     * @return Returns the frequency.
     */
    public final Frequency getFrequency() {
        return frequency;
    }

    /**
     *
     * @return what happens to a leap month, or a day, that doesn't exist. In a Hijri or the Coptic calendar (see
     * {@link RScale}) it applies to any day of the month, and to a day of the year. In the ISO calendar the only day
     * it applies to is 29 February: others that a month or year doesn't have, such as 30 February, are omitted.
     */
    public @Nullable Skip getSkip() {
        return skip;
    }

    /**
     * @return Returns the interval or -1 if the rule does not have an interval defined.
     */
    public final int getInterval() {
        return Optional.ofNullable(interval).orElse(-1);
    }

    /**
     * @return Returns the until or null if there is none.
     */
    public final @Nullable T getUntil() {
        return until != null ? until.getTemporal() : null;
    }

    /**
     * @return Returns the weekStartDay or null if there is none.
     */
    public final @Nullable WeekDay getWeekStartDay() {
        return weekStartDay;
    }

    /**
     * @param weekStartDay The weekStartDay to set.
     * @deprecated will be removed in a future version to support immutable pattern.
     */
    @Deprecated
    public final void setWeekStartDay(final @Nullable WeekDay weekStartDay) {
        this.weekStartDay = weekStartDay;
        if (frequency != null) {
            // May have to update calIncField
            validateFrequency();
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public final String toString() {
        return RecurFormatter.toString(this);
    }

    @Nullable RScale getRScale() {
        return rscale;
    }

    @Nullable TemporalAdapter<T> getUntilAdapter() {
        return until;
    }

    @Nullable Integer getCountValue() {
        return count;
    }

    /**
     * A COUNT only limits the recurrence set when it is positive. A COUNT of zero or less (which the grammar in
     * RFC 5545 section 3.3.10 does not allow, but which is accepted when parsing) is treated as no COUNT, both when
     * deciding whether to skip ahead to the period start and when deciding where the recurrence set ends. Using
     * different conditions for the two would walk every interval from the seed one at a time..
     *
     * @return true if this rule has a COUNT that limits the number of instances
     */
    boolean hasCount() {
        return count != null && count > 0;
    }

    @Nullable Integer getIntervalValue() {
        return interval;
    }

    TemporalUnit getCalIncField() {
        return calIncField;
    }

    int getMaxIncrementCount() {
        return maxIncrementCount;
    }

    /**
     * Returns a list of start dates in the specified period represented by this recur. Any date fields not specified by
     * this recur are retained from the period start, and as such you should ensure the period start is initialised
     * correctly.
     *
     * @param periodStart the start of the period
     * @param periodEnd   the end of the period
     * @return a list of dates
     */
    public final List<T> getDates(final T periodStart, final T periodEnd) {
        return getDates(periodStart, periodStart, periodEnd, -1);
    }

    /**
     * Convenience method for retrieving recurrences in a specified period.
     *
     * @param seed   a seed date for generating recurrence instances
     * @param period the period of returned recurrence dates
     * @return a list of dates
     */
    public final List<T> getDates(final T seed, final Period<? extends Temporal> period) {
        return getDates(seed, period.getStart(), period.getEnd(), -1);
    }

    /**
     * Returns a list of start dates in the specified period represented by this recur. This method includes a base date
     * argument, which indicates the start of the first occurrence of this recurrence. The base date is used to inject
     * default values to return a set of dates in the correct format. For example, if the search start date (start) is
     * Wed, Mar 23, 12:19PM, but the recurrence is Mon - Fri, 9:00AM - 5:00PM, the start dates returned should all be at
     * 9:00AM, and not 12:19PM.
     *
     * @param seed        the start date of this Recurrence's first instance
     * @param periodStart the start of the period
     * @param periodEnd   the end of the period
     * @return a list of dates represented by this recur instance
     */
    public final List<T> getDates(final T seed, final Temporal periodStart, final Temporal periodEnd) {
        return getDates(seed, periodStart, periodEnd, -1);
    }

    /**
     * Returns a list of start dates in the specified period represented by this recur. This method includes a base date
     * argument, which indicates the start of the first occurrence of this recurrence. The base date is used to inject
     * default values to return a set of dates in the correct format. For example, if the search start date (start) is
     * Wed, Mar 23, 12:19PM, but the recurrence is Mon - Fri, 9:00AM - 5:00PM, the start dates returned should all be at
     * 9:00AM, and not 12:19PM.
     *
     * @param seed        the start date of this Recurrence's first instance
     * @param periodStart the start of the period
     * @param periodEnd   the end of the period
     * @param maxCount    limits the number of instances returned. Up to one years
     *                    worth extra may be returned. Less than 0 means no limit
     * @return a list of dates represented by this recur instance
     */
    public final List<T> getDates(final T seed, final Temporal periodStart, final Temporal periodEnd, final int maxCount) {
        final List<T> dates = getDatesAsStream(seed, periodStart, periodEnd, maxCount).collect(Collectors.toList());

        // sort final list..
        if (!TemporalAdapter.isDateTimePrecision(seed)) {
            dates.sort(new TemporalComparator(ChronoUnit.DAYS));
        } else {
            dates.sort(CANDIDATE_SORTER);
        }
        return dates;
    }

    /**
     * A sub-daily frequency (HOURLY, MINUTELY, SECONDLY) cannot apply to a DATE seed, as RFC 5545 3.3.10 forbids
     * BYHOUR, BYMINUTE and BYSECOND with a DATE DTSTART: reject it with the exception the expansion rules throw for
     * those parts, rather than letting java.time throw UnsupportedTemporalTypeException.
     */
    private void requireSupportedSeed(final T seed) {
        if (calIncField != null && !seed.isSupported(calIncField)) {
            throw new IllegalArgumentException("Invalid temporal type for this rule");
        }
    }

    /**
     * The range of BYWEEKNO values. A chronology without aligned weeks of the year (such as the Japanese
     * chronology of a ja-JP-u-ca-japanese default locale, or RSCALE=JAPANESE) uses the ISO range (RFC 5545 3.3.10).
     */
    private static ValueRange weekNoRange(final Function<ChronoField, ValueRange> ranges) {
        try {
            return ranges.apply(ChronoField.ALIGNED_WEEK_OF_YEAR);
        } catch (UnsupportedTemporalTypeException e) {
            return IsoChronology.INSTANCE.range(ChronoField.ALIGNED_WEEK_OF_YEAR);
        }
    }

    public final Stream<T> getDatesAsStream(final T seed, final Temporal periodStart, final Temporal periodEnd,
                                            int maxCount) {
        initRules();
        requireSupportedSeed(seed);
        if (rscalePeriods != null) {
            // the iterator would search until the rule ends, as for getNextDate..
            Objects.requireNonNull(periodEnd, "periodEnd");
            final Iterator<T> dates = new RScaleIterator<>(this, rscalePeriods, seed, periodStart, periodEnd);
            final Stream<T> stream = StreamSupport.stream(Spliterators.spliteratorUnknownSize(dates,
                            Spliterator.ORDERED | Spliterator.DISTINCT | Spliterator.NONNULL), false)
                    .filter(date -> !TemporalAdapter.isBefore(date, periodStart));
            return maxCount < 0 ? stream : stream.limit(maxCount);
        }
        Spliterator<T> spliterator = new RecurDateSpliterator<>(this, seed, periodStart, periodEnd, maxCount);
        return StreamSupport.stream(spliterator, false);
    }

    /**
     * Returns the next date of this recurrence given a seed date
     * and start date.  The seed date indicates the start of the first
     * occurrence of this recurrence. The start date is the
     * starting date to search for the next recurrence.  Return null
     * if there is no occurrence date after start date.
     *
     * @param seed      the start date of this Recurrence's first instance
     * @param startDate the date to start the search
     * @return the next date in the recurrence series after startDate
     */
    public final @Nullable T getNextDate(final T seed, final T startDate) {
        initRules();
        requireSupportedSeed(seed);

        if (rscalePeriods != null) {
            final Iterator<T> dates = new RScaleIterator<>(this, rscalePeriods, seed, startDate, null);
            while (dates.hasNext()) {
                final T date = dates.next();
                if (TemporalAdapter.isAfter(date, startDate)) {
                    return date;
                }
            }
            return null;
        }

        T candidateSeed = seed;
        long incrementMultiplier = 1;

        // optimize the start time for selecting candidates
        // (only applicable where a COUNT is not specified)
        if (!hasCount()) {
            // stepping one interval at a time is linear in the distance from the seed to the start date, so
            // search exponentially then binary search, as RecurDateSpliterator does (#849)..
            final Temporal searchStart = startDate.minus(Math.max(getInterval(), 1), calIncField);
            if (TemporalAdapter.isBefore(seed, searchStart)) {
                long high = 1;
                while (TemporalAdapter.isBefore(increment(seed, high), searchStart)) {
                    high *= 2;
                }
                // the first increment not before searchStart is in (high / 2, high]..
                long low = high / 2 + 1;
                while (low < high) {
                    final long mid = low + (high - low) / 2;
                    if (TemporalAdapter.isBefore(increment(seed, mid), searchStart)) {
                        low = mid + 1;
                    } else {
                        high = mid;
                    }
                }
                candidateSeed = increment(seed, low);
                incrementMultiplier = low + 1;
            }
        }

        // COUNT applies to distinct occurrences, as in RecurDateSpliterator: periods may repeat a candidate.
        final Set<T> occurrences = new HashSet<>();
        int noCandidateIncrementCount = 0;
        T candidate = candidateSeed;
        final AtomicInteger skipBudget = new AtomicInteger(SKIP_BUDGET);

        while (true) {
            if (getUntil() != null && TemporalAdapter.isAfter(candidate, getUntil())) {
                break;
            }

            if (hasCount() && occurrences.size() >= getCount()) {
                break;
            }

            final List<T> candidates = getCandidates(seed, candidateSeed);
            if (!candidates.isEmpty()) {
                noCandidateIncrementCount = 0;
                skipBudget.set(SKIP_BUDGET);

                for (T candidate1 : candidates) {
                    candidate = candidate1;
                    // don't count candidates that occur before the seed date..
                    if (!TemporalAdapter.isBefore(candidate, seed) && (!hasCount() || occurrences.add(candidate))) {
                        // Candidate must be after startDate because
                        // we want the NEXT occurrence
                        if (!TemporalAdapter.isAfter(candidate, startDate)) {
                            continue;
                        } else if (hasCount() && occurrences.size() > getCount()) {
                            break;
                        } else if (!(getUntil() != null && TemporalAdapter.isAfter(candidate, getUntil()))) {
                            return candidate;
                        }
                    }
                }
            } else {
                noCandidateIncrementCount++;
                if ((maxIncrementCount > 0) && (noCandidateIncrementCount > maxIncrementCount)) {
                    break;
                }
                incrementMultiplier = skipExcludedHours(seed, candidateSeed, incrementMultiplier, skipBudget);
                if (incrementMultiplier < 0) {
                    break;
                }
            }
            candidateSeed = increment(seed, incrementMultiplier++);
        }
        return null;
    }

    /**
     * Increments the specified temporal according to the frequency and interval specified in this recurrence rule.
     *
     * @param cal a {@link Temporal} value to increment
     */
    T increment(final T cal, long multiplier) {
        // initialise interval..
        final long calInterval = Math.max(getInterval(), 1) * multiplier;
        //noinspection unchecked
        return (T) cal.plus(calInterval, calIncField);
    }

    /**
     * The days, hours and minutes {@link #skipExcludedHours} may scan before a search finds a date. A budget per search, not per
     * call, bounds rules whose interval never reaches a BYHOUR value.
     */
    static final int SKIP_BUDGET = 366 * 8 * 24;

    /**
     * The multiplier of the next increment to try after a candidate without dates. BYMONTH, BYYEARDAY, BYMONTHDAY,
     * BYDAY and BYHOUR limit an HOURLY, MINUTELY or SECONDLY rule to some hours of some days, and the increments
     * between two of those hours can be more than the search steps through one at a time (thousands of them, against
     * a limit of {@link #getMaxIncrementCount()}). When the candidate is not in such an hour, this is the first
     * increment that is, instead of the next increment. BYMINUTE limits a SECONDLY rule to some minutes of those hours
     * in the same way. A DAILY rule is limited to some days in the same way, such as
     * 29 February, but BYHOUR expands its days.
     *
     * @param seed       the start date of the first instance of this recurrence
     * @param candidate  the candidate seed that has no dates
     * @param multiplier the multiplier of the next increment
     * @param budget     the steps left to scan before a date is found, shared by the calls of one search
     * @return the multiplier to use, which is not less than {@code multiplier}, or -1 to end the search
     */
    long skipExcludedHours(final T seed, final T candidate, final long multiplier, final AtomicInteger budget) {
        final boolean daily = frequency == Frequency.DAILY;
        if (!(daily || isSubDaily()) || rscale != null || (dayList.isEmpty() && monthList.isEmpty()
                && (daily || hourList.isEmpty()) && monthDayList.isEmpty() && yearDayList.isEmpty()
                && Objects.requireNonNull(limitMinutes).isEmpty())
                || !(daily || candidate.isSupported(ChronoField.NANO_OF_DAY))
                || !candidate.isSupported(ChronoField.DAY_OF_WEEK)
                || !candidate.isSupported(ChronoField.MONTH_OF_YEAR)) {
            return multiplier;
        }

        Temporal limited = candidate;
        // once the budget is spent, later calls step one increment and the increment count ends the search
        final boolean fullScan = budget.get() >= SKIP_BUDGET;
        boolean dayFound = false;
        for (int i = 0; budget.getAndDecrement() > 0; i++) {
            if (!isLimitedDay(limited)) {
                // set the time last: a day that starts after a DST gap must not move the start of the next day
                limited = limited.plus(1, ChronoUnit.DAYS);
                if (limited.isSupported(ChronoField.NANO_OF_DAY)) {
                    limited = withEarlierOffsetAtOverlap(limited.with(ChronoField.NANO_OF_DAY, 0));
                }
            } else if (!daily && !isLimitedHour(limited)) {
                dayFound = true;
                // add the rest of the hour: setting its start would repeat an hour that a 30 minute DST overlap splits
                limited = limited.plus(
                        3_600_000_000_000L - limited.getLong(ChronoField.NANO_OF_DAY) % 3_600_000_000_000L, ChronoUnit.NANOS);
            } else if (!daily && !isLimitedMinute(limited)) {
                dayFound = true;
                limited = limited.plus(
                        60_000_000_000L - limited.getLong(ChronoField.NANO_OF_DAY) % 60_000_000_000L, ChronoUnit.NANOS);
            } else {
                if (i == 0) {
                    return multiplier;
                }
                long next = Math.max(multiplier,
                        Math.max(0, (calIncField.between(seed, limited) / Math.max(getInterval(), 1)) - 1));
                while (TemporalAdapter.isBefore(increment(seed, next), limited)) {
                    next++;
                }
                return next;
            }
        }
        // over a century scanned without a matching day: the rule (such as BYMONTH=2;BYMONTHDAY=31) has no more
        return fullScan && !dayFound ? -1 : multiplier;
    }

    @SuppressWarnings("unchecked")
    private boolean isLimitedDay(final Temporal date) {
        // initialised by initRules, which getDates and getNextDate call before skipExcludedHours..
        final Set<Integer> months = Objects.requireNonNull(limitMonths);
        final Set<DayOfWeek> days = Objects.requireNonNull(limitDays);
        final boolean monthMatches = months.isEmpty() || months.contains(date.get(ChronoField.MONTH_OF_YEAR));
        final boolean dayMatches = days.isEmpty() || days.contains(DayOfWeek.of(date.get(ChronoField.DAY_OF_WEEK)));
        return monthMatches && dayMatches
                && (yearDayRule == null || !yearDayRule.apply(List.of((T) date)).isEmpty())
                && (monthDayRule == null || !monthDayRule.apply(List.of((T) date)).isEmpty());
    }

    private boolean isLimitedHour(final Temporal date) {
        final Set<Integer> hours = Objects.requireNonNull(limitHours);
        return hours.isEmpty() || hours.contains(date.get(ChronoField.HOUR_OF_DAY));
    }

    private boolean isLimitedMinute(final Temporal date) {
        final Set<Integer> minutes = Objects.requireNonNull(limitMinutes);
        return minutes.isEmpty() || minutes.contains(date.get(ChronoField.MINUTE_OF_HOUR));
    }

    /**
     * Returns a list of possible dates generated from the applicable BY* rules, using the specified date as a seed.
     *
     * <p>For a {@link ZonedDateTime} seed, a candidate whose local date-time falls in a daylight-saving overlap
     * (the hour that occurs twice when clocks go back) is resolved to the earlier offset, i.e. the offset in force
     * before the transition, as required by RFC 5545 §3.3.5. This is applied once, in {@link #applyTimeRules},
     * because every candidate passes through that method: those produced by the frequency increment and the BY*
     * rules here, and those of {@link #getRScaleCandidates}. It is not applied to an HOURLY, MINUTELY or SECONDLY
     * rule, whose increments are elapsed time rather than a local time named by the rule, so the second instance of
     * a repeated hour is a separate occurrence.</p>
     *
     * @param date  the seed date
     * @return a List of Temporal of the same type as the seed date
     */
    List<T> getCandidates(final T rootSeed, final T date) {
        return applyTimeRules(rootSeed, applyDayRules(rootSeed, date));
    }

    /**
     * Returns the dates of a period of a rule that is calculated in the calendar of its RSCALE rule part.
     *
     * @param rootSeed the start date of the first instance of the recurrence
     * @param index    the number of the period, as for {@link RScalePeriods#getPeriod}
     */
    List<T> getRScaleCandidates(final T rootSeed, final long index) {
        final List<T> dates = Objects.requireNonNull(rscalePeriods).getDates(rootSeed, index);
        if (maxCandidates > 0 && dates.size() > maxCandidates) {
            throw new IllegalArgumentException(String.format(
                    "The rule parts that select days make %d candidates in one period, more than the maximum of "
                            + "%d (%s)", dates.size(), maxCandidates, KEY_MAX_CANDIDATES));
        }
        return applyTimeRules(rootSeed, dates);
    }

    /**
     * Applies the BY* rules that select days, in the ISO calendar.
     */
    private List<T> applyDayRules(final T rootSeed, final T date) {
        List<T> dates = new ArrayList<>();
        dates.add(date);
        if (monthRule != null) {
            checkExpansion(dates.size(), monthExpansion, "BYMONTH");
            dates = monthRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYMONTH processing: " + dates);
            }
        }

        if (weekNoRule != null) {
            checkExpansion(dates.size(), weekNoExpansion, "BYWEEKNO");
            dates = weekNoRule.apply(dates);
            if (weekNoDaysRule != null) {
                dates = weekNoDaysRule.apply(dates);
            }
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYWEEKNO processing: " + dates);
            }
        }

        if (yearDayRule != null) {
            checkExpansion(dates.size(), yearDayExpansion, "BYYEARDAY");
            dates = yearDayRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYYEARDAY processing: " + dates);
            }
        }

        if (monthDayRule != null) {
            checkExpansion(dates.size(), monthDayExpansion, "BYMONTHDAY");
            dates = monthDayRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYMONTHDAY processing: " + dates);
            }
        } else if ((frequency == Frequency.MONTHLY && dayList.isEmpty()) ||
                (frequency == Frequency.YEARLY && yearDayList.isEmpty()
                    && weekNoList.isEmpty() && dayList.isEmpty())) {

            List<Integer> implicitMonthDayList = new NumberList(ChronoField.DAY_OF_MONTH.range(), false);
            // Prefer exact day from seed; fallback to system default timezone if date fields are unsupported (ex. Instant).
            if (rootSeed.isSupported(ChronoField.DAY_OF_MONTH)) {
                implicitMonthDayList.add(rootSeed.get(ChronoField.DAY_OF_MONTH));
            } else {
                implicitMonthDayList.add(new TemporalAdapter<>(rootSeed).toLocalTime().getDayOfMonth());
            }
            ByMonthDayRule<T> implicitRule = new ByMonthDayRule<>(implicitMonthDayList, frequency, skip);
            dates = implicitRule.apply(dates);
        }

        if (dayRule != null) {
            checkExpansion(dates.size(), dayExpansion, "BYDAY");
            dates = dayRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYDAY processing: " + dates);
            }
        } else if (frequency == Frequency.WEEKLY || (frequency == Frequency.YEARLY && yearDayList.isEmpty()
                && !weekNoList.isEmpty() && monthDayList.isEmpty())) {

            ByDayRule<T> implicitRule = new ByDayRule<>(rootSeed, deriveFilterType(), WeekDay.getDayOfWeek(getWeekStartDay()));
            dates = implicitRule.apply(dates);
        }
        return dates;
    }

    /**
     * Applies the BY* rules that select times of day, and then BYSETPOS.
     */
    private List<T> applyTimeRules(final T rootSeed, final List<T> days) {
        List<T> dates = days;
        if (hourRule != null) {
            checkExpansion(dates.size(), hourExpansion, "BYHOUR");
            dates = hourRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYHOUR processing: " + dates);
            }
        }

        if (minuteRule != null) {
            checkExpansion(dates.size(), minuteExpansion, "BYMINUTE");
            dates = minuteRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYMINUTE processing: " + dates);
            }
        }

        if (secondRule != null) {
            checkExpansion(dates.size(), secondExpansion, "BYSECOND");
            dates = secondRule.apply(dates);
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after BYSECOND processing: " + dates);
            }
        }

        if (monthLimitRule != null) {
            dates = monthLimitRule.apply(dates);
        }

        if (rscalePeriods != null) {
            dates = rscalePeriods.atZone(rootSeed, dates);
        }

        // Overlapping selectors must not shift BYSETPOS positions or consume COUNT twice.
        dates = distinctCandidates(dates);
        if (setPosRule != null) {
            // Different positions can select the same occurrence, such as 1 and -1 in a singleton set.
            dates = distinctCandidates(setPosRule.apply(dates));
            // debugging..
            if (log.isDebugEnabled()) {
                log.debug("Dates after SETPOS processing: " + dates);
            }
        }
        // A sub-daily increment adds elapsed time, so both instances of a repeated hour are distinct occurrences.
        if (rootSeed instanceof ZonedDateTime && !isSubDaily()) {
            dates = dates.stream().map(Recur::withEarlierOffsetAtOverlap).collect(Collectors.toList());
        }
        dates.sort(CANDIDATE_SORTER);
        return dates;
    }

    /**
     * RFC 5545 §3.3.5: a local time that occurs twice at a DST transition denotes the first occurrence. java.time
     * arithmetic on a {@link ZonedDateTime} ({@code plus}, {@code with}) prefers the offset of the value being
     * adjusted, so a candidate derived from a seed carrying the post-transition offset would otherwise resolve to
     * the later occurrence (issue #716).
     */
    private boolean isSubDaily() {
        return frequency == Frequency.HOURLY || frequency == Frequency.MINUTELY || frequency == Frequency.SECONDLY;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Temporal> T withEarlierOffsetAtOverlap(final T candidate) {
        if (candidate instanceof ZonedDateTime) {
            return (T) ((ZonedDateTime) candidate).withEarlierOffsetAtOverlap();
        }
        return candidate;
    }

    private List<T> distinctCandidates(List<T> dates) {
        if (dates.size() > 1) {
            return dates.stream().distinct().collect(Collectors.toList());
        }
        return dates;
    }

    private void validateFrequency() {
        if (frequency == null) {
            throw new IllegalArgumentException("A recurrence rule MUST contain a FREQ rule part.");
        }
        if (Frequency.SECONDLY.equals(getFrequency())) {
            calIncField = ChronoUnit.SECONDS;
        } else if (Frequency.MINUTELY.equals(getFrequency())) {
            calIncField = ChronoUnit.MINUTES;
        } else if (Frequency.HOURLY.equals(getFrequency())) {
            calIncField = ChronoUnit.HOURS;
        } else if (Frequency.DAILY.equals(getFrequency())) {
            calIncField = ChronoUnit.DAYS;
        } else if (Frequency.WEEKLY.equals(getFrequency())) {
            calIncField = ChronoUnit.WEEKS;
        } else if (Frequency.MONTHLY.equals(getFrequency())) {
            calIncField = ChronoUnit.MONTHS;
        } else if (Frequency.YEARLY.equals(getFrequency())) {
            if (getWeekNoList().isEmpty()) {
                calIncField = ChronoUnit.YEARS;
            } else {
                calIncField = WeekBasedYears.of(WeekDay.getDayOfWeek(getWeekStartDay()));
            }
        } else {
            throw new IllegalArgumentException("Invalid FREQ rule part '"
                    + frequency + "' in recurrence rule");
        }

    }

    private void initRules() {
        maxCandidates = Configurator.getIntProperty(KEY_MAX_CANDIDATES).orElse(DEFAULT_MAX_CANDIDATES);
        // A repeated BY* value selects the same candidates again, which only the distinct step at the end of
        // getCandidates removes, so every repeat multiplied the candidates of a period and each limit check
        // compared against it again (GHSA-jxfm-j6rg-c6rr). The rules are built from the distinct values; the
        // lists themselves are kept as parsed.
        final List<Month> monthList = distinct(this.monthList);
        final List<Integer> weekNoList = distinct(this.weekNoList);
        final List<Integer> yearDayList = distinct(this.yearDayList);
        final List<Integer> monthDayList = distinct(this.monthDayList);
        final List<WeekDay> dayList = distinct(this.dayList);
        final List<Integer> hourList = distinct(this.hourList);
        final List<Integer> minuteList = distinct(this.minuteList);
        final List<Integer> secondList = distinct(this.secondList);
        final List<Integer> setPosList = distinct(this.setPosList);
        final RScaleCalendar rscaleCalendar = RScaleCalendar.of(rscale);
        rscalePeriods = rscaleCalendar != null ? new RScalePeriods<>(this, rscaleCalendar) : null;
        // In a YEARLY rule BYWEEKNO and BYYEARDAY expand to dates anywhere in the year, which BYMONTH then limits
        // (RFC 5545 §3.3.10). A leap month (RSCALE) may be moved to another month by SKIP, so it is not limited.
        final boolean monthsLimitDays = frequency == Frequency.YEARLY && !monthList.isEmpty()
                && (!weekNoList.isEmpty() || !yearDayList.isEmpty())
                && monthList.stream().noneMatch(Month::isLeapMonth);
        // In a WEEKLY rule BYDAY expands to days of the week, which may fall in another month than the week's
        // start, so BYMONTH limits the expanded days rather than the weeks (RFC 5545 §3.3.10). Where BYMONTH
        // limits the days of BYWEEKNO or BYYEARDAY it doesn't also expand the seed: moving the seed to another
        // month can move it into another week-based year, and every month gives the same days again.
        if (!monthList.isEmpty() && frequency != Frequency.WEEKLY && !monthsLimitDays) {
            monthRule = new ByMonthRule<>(monthList, frequency, skip);
        } else if (frequency == Frequency.YEARLY && !monthDayList.isEmpty() && weekNoList.isEmpty()
                && yearDayList.isEmpty()) {
            // In a YEARLY rule BYMONTHDAY expands to days of every month of the year, not only of the month of
            // the seed (RFC 5545 §3.3.10).
            monthRule = new ByMonthRule<>(ALL_MONTHS, frequency, skip);
        }
        if (!weekNoList.isEmpty()) {
            weekNoRule = new ByWeekNoRule<T>(weekNoList, frequency, WeekDay.getDayOfWeek(weekStartDay));
        }
        if (!yearDayList.isEmpty()) {
            yearDayRule = new ByYearDayRule<T>(yearDayList, frequency);
        }
        if (rscaleCalendar == null
                && ((frequency == Frequency.WEEKLY && !monthList.isEmpty()) || monthsLimitDays)) {
            monthLimitRule = new ByMonthRule<>(monthList, Frequency.MONTHLY, skip);
        }
        // In a YEARLY rule BYYEARDAY and BYWEEKNO already select days, so BYMONTHDAY limits those days instead of
        // expanding each of them to other days of its month.
        final boolean limitMonthDays = frequency == Frequency.YEARLY && !monthDayList.isEmpty()
                && (!weekNoList.isEmpty() || !yearDayList.isEmpty());
        if (!monthDayList.isEmpty()) {
            monthDayRule = new ByMonthDayRule<>(monthDayList, limitMonthDays ? Frequency.DAILY : frequency, skip);
        }
        if (limitMonthDays && yearDayList.isEmpty()) {
            // BYWEEKNO gives one day of each week, but BYMONTHDAY may match any of them
            weekNoDaysRule = new ByDayRule<>(ALL_DAYS, Frequency.WEEKLY, WeekDay.getDayOfWeek(weekStartDay));
        }
        if (!dayList.isEmpty()) {
            Frequency filterType = deriveFilterType();
            // BYMONTHDAY and BYYEARDAY make BYDAY a limit, but its offsets still count within the month or year
            // (RFC 5545 §3.3.10). Offsets are not allowed with other frequencies or with BYWEEKNO.
            boolean limitOffsets = filterType == Frequency.DAILY && weekNoList.isEmpty()
                    && (frequency == Frequency.MONTHLY || frequency == Frequency.YEARLY)
                    && dayList.stream().anyMatch(day -> day.getOffset() != 0);
            if (limitOffsets) {
                filterType = monthList.isEmpty() ? frequency : Frequency.MONTHLY;
            }
            dayRule = new ByDayRule<>(dayList, filterType, WeekDay.getDayOfWeek(weekStartDay), limitOffsets);
        }
        if (!hourList.isEmpty()) {
            hourRule = new ByHourRule<>(hourList, frequency);
        }
        if (!minuteList.isEmpty()) {
            minuteRule = new ByMinuteRule<>(minuteList, frequency);
        }
        if (!secondList.isEmpty()) {
            secondRule = new BySecondRule<>(secondList, frequency);
        }
        if (!setPosList.isEmpty()) {
            setPosRule = new BySetPosRule<T>(setPosList);
        }

        // How many candidates each part can make of one candidate (RFC 5545 §3.3.10, the table of BY* parts that
        // expand or limit for each FREQ). A part that limits makes at most one.
        monthExpansion = monthRule == null || frequency != Frequency.YEARLY ? 1
                : (monthList.isEmpty() ? ALL_MONTHS.size() : monthList.size());
        weekNoExpansion = Math.max(1L, weekNoList.size()) * (weekNoDaysRule == null ? 1 : ALL_DAYS.size());
        yearDayExpansion = frequency == Frequency.YEARLY ? Math.max(1, yearDayList.size()) : 1;
        monthDayExpansion = !limitMonthDays && (frequency == Frequency.MONTHLY || frequency == Frequency.YEARLY)
                ? Math.max(1, monthDayList.size()) : 1;
        if (dayList.isEmpty() || !monthDayList.isEmpty() || !yearDayList.isEmpty()
                || !coarserThan(Frequency.DAILY)) {
            dayExpansion = 1;
        } else if (frequency == Frequency.WEEKLY || !weekNoList.isEmpty()) {
            // the days of one week..
            dayExpansion = dayList.size();
        } else if (frequency == Frequency.MONTHLY || !monthList.isEmpty()) {
            // a day of the week occurs at most five times in a month..
            dayExpansion = 5L * dayList.size();
        } else {
            // ..and at most 53 times in a year
            dayExpansion = 53L * dayList.size();
        }
        hourExpansion = coarserThan(Frequency.HOURLY) ? Math.max(1, hourList.size()) : 1;
        minuteExpansion = coarserThan(Frequency.MINUTELY) ? Math.max(1, minuteList.size()) : 1;
        secondExpansion = coarserThan(Frequency.SECONDLY) ? Math.max(1, secondList.size()) : 1;

        limitMonths = monthList.stream().map(Month::getMonthOfYear).collect(Collectors.toSet());
        limitDays = dayList.stream().map(WeekDay::getDayOfWeek).collect(Collectors.toSet());
        limitHours = new HashSet<>(hourList);
        // BYMINUTE also limits a MINUTELY rule, but never excludes more than 59 increments of it
        limitMinutes = frequency == Frequency.SECONDLY ? new HashSet<>(minuteList) : Set.of();
    }

    private static <E> List<E> distinct(final List<E> values) {
        return values.size() < 2 ? values : new ArrayList<>(new LinkedHashSet<>(values));
    }

    /**
     * Throws if applying a BY* rule part that expands each candidate to at most the specified number would exceed
     * the candidates allowed for one period ({@link #KEY_MAX_CANDIDATES}). Checked before the part is applied, so
     * that the candidates are never built.
     */
    private void checkExpansion(final int candidates, final long perCandidate, final String part) {
        if (maxCandidates > 0 && candidates * perCandidate > maxCandidates) {
            throw new IllegalArgumentException(String.format(
                    "%s would expand %d candidates to as many as %d in one period, more than the maximum of %d (%s)",
                    part, candidates, candidates * perCandidate, maxCandidates, KEY_MAX_CANDIDATES));
        }
    }

    private boolean coarserThan(final Frequency other) {
        return frequency.compareTo(other) > 0;
    }

    /**
     * @param count The count to set.
     * @deprecated will be removed in a future version to support immutable pattern.
     */
    @Deprecated
    public final void setCount(final int count) {
        this.count = count;
        this.until = null;
    }

    /**
     * @param frequency The frequency to set.
     * @deprecated will be removed in a future version to support immutable pattern.
     */
    @Deprecated
    public final void setFrequency(final String frequency) {
        this.frequency = Enums.parse(Frequency.class, frequency,FREQ);
        validateFrequency();
    }

    /**
     * @param interval The interval to set.
     * @deprecated will be removed in a future version to support immutable pattern.
     */
    @Deprecated
    public final void setInterval(final int interval) {
        this.interval = interval;
    }

    /**
     * @param until The until to set.
     * @deprecated will be removed in a future version to support immutable pattern.
     */
    @Deprecated
    public final void setUntil(final T until) {
        this.until = new TemporalAdapter<>(until);
        this.count = -1;
    }

    /**
     * @param stream
     * @throws IOException
     * @throws ClassNotFoundException
     */
    private void readObject(final java.io.ObjectInputStream stream) throws IOException, ClassNotFoundException {
        stream.defaultReadObject();
        log = LoggerFactory.getLogger(Recur.class);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Recur recur = (Recur) o;
        return frequency == recur.frequency && skip == recur.skip && Objects.equals(until, recur.until) &&
                rscale == recur.rscale && Objects.equals(count, recur.count) && Objects.equals(interval, recur.interval) &&
                Objects.equals(secondList, recur.secondList) && Objects.equals(minuteList, recur.minuteList) &&
                Objects.equals(hourList, recur.hourList) && Objects.equals(dayList, recur.dayList) &&
                Objects.equals(monthDayList, recur.monthDayList) && Objects.equals(yearDayList, recur.yearDayList) &&
                Objects.equals(weekNoList, recur.weekNoList) && Objects.equals(monthList, recur.monthList) &&
                Objects.equals(setPosList, recur.setPosList) && Objects.equals(weekStartDay, recur.weekStartDay);
    }

    @Override
    public int hashCode() {
        return Objects.hash(frequency, skip, until, rscale, count, interval, secondList, minuteList, hourList, dayList,
                monthDayList, yearDayList, weekNoList, monthList, setPosList, weekStartDay);
    }

    /**
     * Support for building Recur instances.
     */
    public static class Builder<T extends Temporal> {

        private @Nullable Frequency frequency;

        private @Nullable Skip skip;

        private @Nullable T until;

        private @Nullable RScale rscale;

        private @Nullable Integer count;

        private @Nullable Integer interval;

        private @Nullable List<Integer> secondList;

        private @Nullable List<Integer> minuteList;

        private @Nullable List<Integer> hourList;

        private @Nullable List<WeekDay> dayList;

        private @Nullable List<Integer> monthDayList;

        private @Nullable List<Integer> yearDayList;

        private @Nullable List<Integer> weekNoList;

        private @Nullable List<Month> monthList;

        private @Nullable List<Integer> setPosList;

        private @Nullable WeekDay weekStartDay;

        public Builder() {
        }

        /**
         * Initialise builder using an existing recurrence.
         * @param recur a non-null recurrence.
         */
        public Builder(Recur<T> recur) {
            Objects.requireNonNull(recur);
            this.frequency = recur.frequency;
            this.rscale = recur.rscale;
            this.skip = recur.skip;
            this.until = recur.until != null ? recur.until.getTemporal() : null;
            this.count = recur.count;
            this.interval = recur.interval;
            this.secondList = recur.secondList;
            this.minuteList = recur.minuteList;
            this.hourList = recur.hourList;
            this.dayList = recur.dayList;
            this.monthDayList = recur.monthDayList;
            this.yearDayList = recur.yearDayList;
            this.weekNoList = recur.weekNoList;
            this.monthList = recur.monthList;
            this.setPosList = recur.setPosList;
            this.weekStartDay = recur.weekStartDay;
        }

        public Builder<T> frequency(Frequency frequency) {
            this.frequency = frequency;
            return this;
        }

        public Builder<T> skip(@Nullable Skip skip) {
            this.skip = skip;
            return this;
        }

        public Builder<T> until(@Nullable T until) {
            this.until = until;
            return this;
        }

        public Builder<T> rscale(@Nullable RScale rscale) {
            this.rscale = rscale;
            return this;
        }

        public Builder<T> count(@Nullable Integer count) {
            this.count = count;
            return this;
        }

        public Builder<T> interval(@Nullable Integer interval) {
            this.interval = interval;
            return this;
        }

        public Builder<T> secondList(Integer...seconds) {
            return secondList(Arrays.asList(seconds));
        }

        public Builder<T> secondList(List<Integer> secondList) {
            this.secondList = secondList;
            return this;
        }

        public Builder<T> minuteList(Integer...minutes) {
            return minuteList(Arrays.asList(minutes));
        }

        public Builder<T> minuteList(List<Integer> minuteList) {
            this.minuteList = minuteList;
            return this;
        }

        public Builder<T> hourList(Integer...hours) {
            return hourList(Arrays.asList(hours));
        }

        public Builder<T> hourList(List<Integer> hourList) {
            this.hourList = hourList;
            return this;
        }

        public Builder<T> dayList(WeekDay...days) {
            return dayList(new WeekDayList(days));
        }

        public Builder<T> dayList(List<WeekDay> dayList) {
            this.dayList = dayList;
            return this;
        }

        public Builder<T> monthDayList(Integer...monthDays) {
            return monthDayList(Arrays.asList(monthDays));
        }

        public Builder<T> monthDayList(List<Integer> monthDayList) {
            this.monthDayList = monthDayList;
            return this;
        }

        public Builder<T> yearDayList(Integer...yearDays) {
            return yearDayList(Arrays.asList(yearDays));
        }

        public Builder<T> yearDayList(List<Integer> yearDayList) {
            this.yearDayList = yearDayList;
            return this;
        }

        public Builder<T> weekNoList(Integer...weekNos) {
            return weekNoList(Arrays.asList(weekNos));
        }

        public Builder<T> weekNoList(List<Integer> weekNoList) {
            this.weekNoList = weekNoList;
            return this;
        }

        public Builder<T> monthList(Month...months) {
            return monthList(Arrays.asList(months));
        }

        public Builder<T> monthList(List<Month> monthList) {
            this.monthList = monthList;
            return this;
        }

        public Builder<T> setPosList(Integer...setPos) {
            return setPosList(Arrays.asList(setPos));
        }

        public Builder<T> setPosList(List<Integer> setPosList) {
            this.setPosList = setPosList;
            return this;
        }

        public Builder<T> weekStartDay(@Nullable WeekDay weekStartDay) {
            this.weekStartDay = weekStartDay;
            return this;
        }

        public Recur<T> build() {
            final Function<ChronoField, ValueRange> ranges = rscale != null ? rscale.ranges()
                    : Chronology.ofLocale(Locale.getDefault())::range;

            if (frequency == null) {
                throw new IllegalArgumentException("A recurrence rule MUST contain a FREQ rule part.");
            }
            Recur<T> recur = new Recur<>();
            recur.frequency = frequency;
            recur.rscale = rscale;
            recur.skip = skip;
            if (until != null) {
                recur.until = new TemporalAdapter<T>(until);
            }
            recur.count = count;
            recur.interval = interval;
            if (secondList != null) {
                recur.secondList = new NumberList(secondList, ranges.apply(ChronoField.SECOND_OF_MINUTE), false);
            }
            if (minuteList != null) {
                recur.minuteList = new NumberList(minuteList, ranges.apply(ChronoField.MINUTE_OF_HOUR), false);
            }
            if (hourList != null) {
                recur.hourList = new NumberList(hourList, ranges.apply(ChronoField.HOUR_OF_DAY), false);
            }
            if (dayList != null) {
                recur.dayList.addAll(dayList);
            }
            if (monthDayList != null) {
                recur.monthDayList = new NumberList(monthDayList, ranges.apply(ChronoField.DAY_OF_MONTH), true);
            }
            if (yearDayList != null) {
                recur.yearDayList = new NumberList(yearDayList, ranges.apply(ChronoField.DAY_OF_YEAR), true);
            }
            if (weekNoList != null) {
                recur.weekNoList = new NumberList(weekNoList, weekNoRange(ranges), true);
            }
            if (monthList != null) {
                recur.monthList = new MonthList(monthList, ranges.apply(ChronoField.MONTH_OF_YEAR));
            }
            if (setPosList != null) {
                recur.setPosList = new NumberList(setPosList, ranges.apply(ChronoField.DAY_OF_YEAR), true);
            }
            recur.weekStartDay = weekStartDay;
            recur.validateFrequency();
            return recur;
        }
    }
}
