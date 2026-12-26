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

import org.jspecify.annotations.Nullable;
import org.threeten.extra.chrono.CopticChronology;

import java.time.LocalDate;
import java.time.chrono.HijrahChronology;
import java.time.temporal.ChronoField;
import java.time.temporal.ValueRange;

/**
 * The calendars that recurrence rules are calculated in for an RSCALE rule part (RFC 7529 section 4). Dates are
 * exchanged as epoch days, as in {@link LocalDate#toEpochDay()}. A calendar only defines where its months start: the
 * lengths of months and years follow from that.
 */
abstract class RScaleCalendar {

    /**
     * The arithmetic Hijri calendar from the civil epoch (Friday).
     */
    private static final RScaleCalendar ISLAMIC_CIVIL = new TabularHijri(LocalDate.of(622, 7, 19));

    /**
     * The arithmetic Hijri calendar from the astronomical epoch (Thursday).
     */
    private static final RScaleCalendar ISLAMIC_TBLA = new TabularHijri(LocalDate.of(622, 7, 18));

    private static final RScaleCalendar COPTIC = new Coptic();

    /**
     * The last year, and as a negative the first, that rules are calculated in. CopticChronology has a few more.
     */
    private static final long MAX_YEAR = 980_000;

    /**
     * An epoch day that is after the last year in all the calendars, and that all of them can still calculate with.
     */
    private static final long MAX_EPOCH_DAY = 360_000_000;

    private final int monthsInYear;

    private final double meanYearLength;

    private RScaleCalendar(int monthsInYear, double meanYearLength) {
        this.monthsInYear = monthsInYear;
        this.meanYearLength = meanYearLength;
    }

    /**
     * @param rscale an RSCALE value
     * @return the calendar of that value, or null if rules with that value are calculated in the ISO calendar
     */
    static @Nullable RScaleCalendar of(Recur.@Nullable RScale rscale) {
        if (rscale == null) {
            return null;
        }
        switch (rscale) {
            case ISLAMIC:
            case ISLAMIC_UMALQURA: return UmmAlQura.INSTANCE;
            case ISLAMIC_CIVIL: return ISLAMIC_CIVIL;
            case ISLAMIC_TBLA: return ISLAMIC_TBLA;
            case COPTIC: return COPTIC;
            default: return null;
        }
    }

    /**
     * @param year  a year of this calendar
     * @param month a month from 1 to {@link #getMonthsInYear()}
     * @return the epoch day of the first day of the month
     */
    abstract long monthStart(long year, int month);

    /**
     * Whether rules are calculated in a year. The others are out of range for some of the calendars.
     */
    static boolean isYearInRange(long year) {
        return Math.abs(year) <= MAX_YEAR;
    }

    /**
     * Whether rules are calculated for a day, as {@link #isYearInRange(long)}.
     */
    static boolean isDayInRange(long epochDay) {
        return Math.abs(epochDay) <= MAX_EPOCH_DAY;
    }

    final int getMonthsInYear() {
        return monthsInYear;
    }

    final long yearStart(long year) {
        return monthStart(year, 1);
    }

    final int lengthOfMonth(long year, int month) {
        final long next = month < monthsInYear ? monthStart(year, month + 1) : yearStart(year + 1);
        return (int) (next - monthStart(year, month));
    }

    final int lengthOfYear(long year) {
        return (int) (yearStart(year + 1) - yearStart(year));
    }

    /**
     * @param epochDay an epoch day
     * @return the date of that day in this calendar
     */
    final Date dateOf(long epochDay) {
        long year = 1 + (long) Math.floor((epochDay - yearStart(1)) / meanYearLength);
        while (yearStart(year) > epochDay) {
            year--;
        }
        while (yearStart(year + 1) <= epochDay) {
            year++;
        }
        // no month is longer than 30 days, so this is the month or one before it..
        int month = Math.min(monthsInYear, (int) ((epochDay - yearStart(year)) / 30) + 1);
        while (month < monthsInYear && monthStart(year, month + 1) <= epochDay) {
            month++;
        }
        return new Date(year, month, (int) (epochDay - monthStart(year, month)) + 1);
    }

    /**
     * A date in one of these calendars.
     */
    static final class Date {

        final long year;

        final int month;

        final int day;

        private Date(long year, int month, int day) {
            this.year = year;
            this.month = month;
            this.day = day;
        }
    }

    /**
     * Months of 30 and 29 days in turn, with a 30th day in the last month of 11 years in every 30 (years 2, 5, 7,
     * 10, 13, 16, 18, 21, 24, 26 and 29).
     */
    private static final class TabularHijri extends RScaleCalendar {

        private final long epoch;

        private TabularHijri(LocalDate epoch) {
            super(12, 10_631 / 30d);
            this.epoch = epoch.toEpochDay();
        }

        @Override
        long monthStart(long year, int month) {
            return epoch + (year - 1) * 354 + Math.floorDiv(3 + 11 * year, 30L) + (59L * (month - 1) + 1) / 2;
        }
    }

    /**
     * The Umm al-Qura calendar for the years java.time has data for (AH 1300 to 1600), and the civil calendar, which
     * it meets without a gap or an overlap, for other years.
     * <p>
     * HijrahChronology reads its data from a resource of the JDK the first time it is used, and a native image may not
     * have it. So the instance is here, and not with the other calendars, to load this class only for the rules that
     * need it.
     */
    private static final class UmmAlQura extends RScaleCalendar {

        private static final RScaleCalendar INSTANCE = new UmmAlQura();

        private static final ValueRange YEARS = HijrahChronology.INSTANCE.range(ChronoField.YEAR);

        private UmmAlQura() {
            super(12, 10_631 / 30d);
        }

        @Override
        long monthStart(long year, int month) {
            if (YEARS.isValidValue(year)) {
                return HijrahChronology.INSTANCE.date((int) year, month, 1).toEpochDay();
            }
            return ISLAMIC_CIVIL.monthStart(year, month);
        }
    }

    /**
     * Twelve months of 30 days, and a thirteenth of 5 days or 6 in a leap year.
     */
    private static final class Coptic extends RScaleCalendar {

        private Coptic() {
            super(13, 365.25);
        }

        @Override
        long monthStart(long year, int month) {
            final int prolepticYear = CopticChronology.INSTANCE.range(ChronoField.YEAR)
                    .checkValidIntValue(year, ChronoField.YEAR);
            return CopticChronology.INSTANCE.date(prolepticYear, month, 1).toEpochDay();
        }
    }
}
