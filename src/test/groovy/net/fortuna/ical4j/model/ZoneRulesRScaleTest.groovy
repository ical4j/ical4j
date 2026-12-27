/*
 *  Copyright (c) 2026, Ben Fortuna
 *  All rights reserved.
 *
 *  Redistribution and use in source and binary forms, with or without
 *  modification, are permitted provided that the following conditions
 *  are met:
 *
 *   o Redistributions of source code must retain the above copyright
 *  notice, this list of conditions and the following disclaimer.
 *
 *   o Redistributions in binary form must reproduce the above copyright
 *  notice, this list of conditions and the following disclaimer in the
 *  documentation and/or other materials provided with the distribution.
 *
 *   o Neither the name of Ben Fortuna nor the names of any other contributors
 *  may be used to endorse or promote products derived from this software
 *  without specific prior written permission.
 *
 *  THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 *  "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 *  LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 *  A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 *  CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 *  EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 *  PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 *  PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 *  LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 *  NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 *  SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 */

package net.fortuna.ical4j.model

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.component.VTimeZone
import org.threeten.extra.chrono.CopticDate
import spock.lang.Specification

import java.time.*
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.time.temporal.TemporalAdjusters
import java.time.zone.ZoneRules

/**
 * Zone rules of definitions with observances that recur in the Hijri or Coptic calendar (RFC 7529), which are on
 * another Gregorian date every year.
 */
class ZoneRulesRScaleTest extends Specification {

    static final String RAMADAN = 'RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1'

    static final String SHAWWAL = 'RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=10;BYMONTHDAY=1'

    /** An observance at +01:00 (DAYLIGHT) or +00:00 (STANDARD), changing from the other one. */
    static String observance(String name, String start, String... lines) {
        def offsets = name == 'DAYLIGHT' ? ['+0000', '+0100'] : ['+0100', '+0000']
        """BEGIN:$name
DTSTART:$start
TZOFFSETFROM:${offsets[0]}
TZOFFSETTO:${offsets[1]}
${lines.join('\n')}
END:$name
"""
    }

    static Calendar calendar(List<String> observances, String components = '') {
        new CalendarBuilder().build(new StringReader("""BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//ical4j//test//EN
BEGIN:VTIMEZONE
TZID:Test/RScale
${observances.join()}END:VTIMEZONE
${components}END:VCALENDAR
"""))
    }

    static ZoneRules rules(String... observances) {
        new ZoneRulesBuilder().vTimeZone(timeZone(observances)).build()
    }

    static VTimeZone timeZone(String... observances) {
        calendar(observances.toList()).getComponent('VTIMEZONE').get()
    }

    static int hoursAt(ZoneRules rules, LocalDate date) {
        rules.getOffset(date.atTime(12, 0).toInstant(ZoneOffset.UTC)).totalSeconds / 3600
    }

    static LocalDate hijri(int year, int month, int day) {
        LocalDate.from(HijrahDate.of(year, month, day))
    }

    static LocalDate lastSunday(int year, int month) {
        LocalDate.of(year, month, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SUNDAY))
    }

    static String basic(LocalDate date) {
        date.format(DateTimeFormatter.BASIC_ISO_DATE)
    }

    def 'a zone with a break in Ramadan has it in every year'() {
        given:
        def rules = rules(observance('STANDARD', '20190506T030000', "RRULE:$RAMADAN"),
                observance('DAYLIGHT', '20190604T020000', "RRULE:$SHAWWAL"))

        expect: 'the days on both sides of each change, with one 95 years from now the last'
        def lastYear = HijrahDate.from(LocalDate.now().plusYears(95)).get(ChronoField.YEAR)
        (1441..lastYear).each { year ->
            def ramadan = hijri(year, 9, 1)
            def shawwal = hijri(year, 10, 1)
            assert [ramadan.minusDays(1), ramadan, shawwal.minusDays(1), shawwal]
                    .collect { hoursAt(rules, it) } == [1, 0, 0, 1]
        }

        and: 'the local time of a change'
        rules.getOffset(Instant.parse('2027-02-08T01:59:59Z')) == ZoneOffset.ofHours(1)
        rules.getOffset(Instant.parse('2027-02-08T02:00:00Z')) == ZoneOffset.UTC
        rules.getOffset(Instant.parse('2027-03-09T01:59:59Z')) == ZoneOffset.UTC
        rules.getOffset(Instant.parse('2027-03-09T02:00:00Z')) == ZoneOffset.ofHours(1)

        and: 'no change is repeated on the same Gregorian date in every year'
        rules.transitionRules.isEmpty()
    }

    def 'the zone rules have the offsets of the observances in force'() {
        given:
        def timeZone = timeZone(observance('STANDARD', '20190506T030000', "RRULE:$standard"),
                observance('DAYLIGHT', '20190604T020000', "RRULE:$daylight"))
        def rules = new ZoneRulesBuilder().vTimeZone(timeZone).build()

        expect:
        (0..400).collect { LocalDate.of(2020, 1, 4).plusDays(it * 11L) }.each {
            def inForce = timeZone.getApplicableObservance(it.atTime(12, 0).toInstant(ZoneOffset.UTC))
            assert hoursAt(rules, it) == (inForce.name == 'DAYLIGHT' ? 1 : 0)
        }

        where:
        standard                                                     | daylight
        RAMADAN                                                      | SHAWWAL
        'RSCALE=ISLAMIC-CIVIL;FREQ=YEARLY;BYMONTH=9;BYDAY=1SU'       | 'RSCALE=ISLAMIC-TBLA;FREQ=YEARLY;BYMONTH=10;BYDAY=-1FR'
        'RSCALE=ISLAMIC;FREQ=YEARLY;BYYEARDAY=237'                   | 'RSCALE=ISLAMIC;FREQ=YEARLY;BYYEARDAY=267'
        'RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=-1'         | 'RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=8;BYMONTHDAY=1'
        'FREQ=YEARLY;BYMONTH=1;BYDAY=1SU'                            | SHAWWAL
    }

    def 'an event has the offset of Ramadan only in Ramadan'() {
        given: 'Ramadan is from 2027-02-08 to 2027-03-08'
        def calendar = calendar([observance('STANDARD', '20190506T030000', "RRULE:$RAMADAN"),
                                 observance('DAYLIGHT', '20190604T020000', "RRULE:$SHAWWAL")], '''BEGIN:VEVENT
UID:1
DTSTAMP:20260101T000000Z
DTSTART;TZID=Test/RScale:20270115T120000
RRULE:FREQ=MONTHLY;COUNT=3
END:VEVENT
''')
        VEvent event = calendar.getComponent('VEVENT').get()
        def year = new Period<>(Instant.parse('2027-01-01T00:00:00Z'), Instant.parse('2028-01-01T00:00:00Z'))

        expect:
        event.calculateRecurrenceSet(year).collect { Instant.from(it.start).toString() } ==
                ['2027-01-15T11:00:00Z', '2027-02-15T12:00:00Z', '2027-03-15T11:00:00Z']
    }

    def 'a zone with a Gregorian summer time and a break in Ramadan has both on #date'() {
        given: 'summer time from October to April'
        def rules = rules(observance('DAYLIGHT', '20231001T020000', 'RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=1SU'),
                observance('STANDARD', '20240407T030000', 'RRULE:FREQ=YEARLY;BYMONTH=4;BYDAY=1SU'),
                observance('STANDARD', '20240311T030000', "RRULE:$RAMADAN"),
                observance('DAYLIGHT', '20250330T020000', "RRULE:$SHAWWAL"))

        expect:
        hoursAt(rules, LocalDate.parse(date)) == hours

        and: 'no yearly rules of only the summer time, which would depend on the time of year that they are built in'
        rules.transitionRules.isEmpty()

        where:
        date         | hours
        '2025-02-28' | 1
        '2025-03-01' | 0 // Ramadan
        '2025-03-31' | 1
        '2025-04-06' | 0 // winter time
        '2025-10-05' | 1
        '2028-01-27' | 1
        '2028-01-28' | 0 // Ramadan
        '2028-02-26' | 1
        '2028-04-01' | 1
        '2028-04-02' | 0 // winter time
        '2028-09-30' | 0
        '2028-10-01' | 1
        '2029-01-15' | 1
        '2029-01-16' | 0 // Ramadan
        '2029-02-14' | 1
    }

    def 'a zone changes in the 13th month of the Coptic calendar'() {
        given:
        def rules = rules(
                observance('STANDARD', '20190906T030000', 'RRULE:RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1'),
                observance('DAYLIGHT', '20190409T020000', 'RRULE:RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=8;BYMONTHDAY=1'))

        expect:
        (1736..1800).each { year ->
            def spring = LocalDate.from(CopticDate.of(year, 8, 1))
            def autumn = LocalDate.from(CopticDate.of(year, 13, 1))
            assert [spring.minusDays(1), spring, autumn.minusDays(1), autumn]
                    .collect { hoursAt(rules, it) } == [0, 1, 1, 0]
        }
    }

    def 'a break in Ramadan that has ended leaves the yearly rules of the Gregorian summer time'() {
        given: 'the summer times of Morocco until 2018, as if only the break had been abolished'
        def rules = rules(observance('DAYLIGHT', '20130331T020000', 'RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU'),
                observance('STANDARD', '20131027T030000', 'RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=-1SU'),
                observance('STANDARD', '20130709T030000', "RRULE:$RAMADAN;UNTIL=20180601T000000Z"),
                observance('DAYLIGHT', '20130808T020000', "RRULE:$SHAWWAL;UNTIL=20180701T000000Z"))

        expect: 'the past break, in 2017 from 27 May to 24 June'
        ['2017-05-26', '2017-05-27', '2017-06-24', '2017-06-25', '2017-10-28', '2017-10-29']
                .collect { hoursAt(rules, LocalDate.parse(it)) } == [1, 0, 0, 1, 1, 0]

        and:
        rules.transitionRules*.month == [java.time.Month.MARCH, java.time.Month.OCTOBER]
        ['2300-05-26', '2300-12-26'].collect { hoursAt(rules, LocalDate.parse(it)) } == [1, 0]
    }

    def 'an observance that has ended in a Hijri or Coptic calendar does not become a yearly rule: #rule'() {
        given: 'a summer time that is not followed by another standard time'
        def rules = rules(observance('STANDARD', '20150906T030000', "RRULE:$rule;UNTIL=20201231T000000Z"),
                observance('DAYLIGHT', '20150331T020000', 'RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU'))

        expect:
        rules.transitionRules.isEmpty()
        ['2030-01-15', '2030-07-15', '2030-12-15'].every { hoursAt(rules, LocalDate.parse(it)) == 1 }

        where:
        rule << [RAMADAN, 'RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1']
    }

    def 'the other observances of the zone have their onsets in the coming years too'() {
        given: 'an observance that starts in two years, and one with a single date in ten'
        def start = LocalDate.now().plusYears(2)
        def date = LocalDate.now().plusYears(10).withMonth(6).withDayOfMonth(15)
        // an hour later than the other onsets, as Ramadan starts on 1 January in some years
        def rules = rules(observance('STANDARD', '20190506T040000', "RRULE:$RAMADAN"),
                observance('DAYLIGHT', "${start.year}0101T020000", 'RRULE:FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=1'),
                observance('DAYLIGHT', '20190604T020000', "RDATE:${date.year}0615T020000"))
        def lastYear = LocalDate.now().year + ZoneRulesBuilder.RSCALE_TRANSITION_YEARS
        def onsets = rules.transitions.findAll { it.offsetAfter == ZoneOffset.ofHours(1) }*.dateTimeBefore*.toLocalDate()
                .findAll { it.year < lastYear } // the time of day of the test decides on the last year

        expect:
        onsets == ([LocalDate.of(2019, 6, 4), date] +
                (start.year..<lastYear).collect { LocalDate.of(it, 1, 1) }).sort()
    }

    def 'an observance that recurs more often than yearly keeps its past onsets: #frequency'() {
        given: 'a standard time from the first Monday in Ramadan, since five years ago'
        def thisYear = HijrahDate.now().get(ChronoField.YEAR)
        def standardStart = hijri(thisYear - 5, 9, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        def daylightStart = hijri(thisYear - 5, 10, 1).with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        def rules = rules(observance('STANDARD', "${basic(standardStart)}T030000",
                "RRULE:RSCALE=ISLAMIC;FREQ=$frequency;BYMONTH=9;BYDAY=MO"),
                observance('DAYLIGHT', "${basic(daylightStart)}T020000",
                        "RRULE:RSCALE=ISLAMIC;FREQ=$frequency;BYMONTH=10;BYDAY=MO"))

        expect: 'the days in Ramadan and those after it'
        (thisYear - 4..thisYear - 1).each { year ->
            assert [hijri(year, 9, 15), hijri(year, 11, 15)].collect { hoursAt(rules, it) } == [0, 1]
        }

        where:
        frequency << ['DAILY', 'WEEKLY']
    }

    def 'a Gregorian summer time with monthly rules keeps its past onsets'() {
        given: 'a summer time since 20 years ago, and a break in Ramadan since three'
        def year = LocalDate.now().year - 20
        def ramadan = HijrahDate.now().get(ChronoField.YEAR) - 3
        def sundays = 'BYDAY=SU;BYMONTHDAY=25,26,27,28,29,30,31'
        def rules = rules(observance('DAYLIGHT', "${basic(lastSunday(year, 3))}T020000",
                "RRULE:FREQ=MONTHLY;BYMONTH=3;$sundays"),
                observance('STANDARD', "${basic(lastSunday(year, 10))}T030000",
                        "RRULE:FREQ=MONTHLY;BYMONTH=10;$sundays"),
                observance('STANDARD', "${basic(hijri(ramadan, 9, 1))}T030000", "RRULE:$RAMADAN"),
                observance('DAYLIGHT', "${basic(hijri(ramadan, 10, 1))}T020000", "RRULE:$SHAWWAL"))

        expect: 'the summer time in the years before the first break'
        (year + 1..year + 15).each { summer ->
            assert [LocalDate.of(summer, 1, 1), LocalDate.of(summer, 7, 1), LocalDate.of(summer, 12, 1)]
                    .collect { hoursAt(rules, it) } == [0, 1, 0]
        }
    }

    def 'only the second rule of each observance is in a Hijri calendar'() {
        given: 'a standard time in Ramadan, and in a Gregorian month about half a year after the next ones'
        def year = HijrahDate.now().get(ChronoField.YEAR) + 1
        def month = hijri(year, 9, 1).plusMonths(5).withDayOfMonth(1)
        def nextMonth = month.plusMonths(1)
        def rules = rules(observance('STANDARD', '20190506T030000',
                "RRULE:FREQ=YEARLY;BYMONTH=$month.monthValue;BYMONTHDAY=1", "RRULE:$RAMADAN"),
                observance('DAYLIGHT', '20190604T020000',
                        "RRULE:FREQ=YEARLY;BYMONTH=$nextMonth.monthValue;BYMONTHDAY=1", "RRULE:$SHAWWAL"))

        expect: 'the days on both sides of each change'
        [[hijri(year, 9, 1), hijri(year, 10, 1)], [month, nextMonth], [hijri(year + 1, 9, 1), hijri(year + 1, 10, 1)]]
                .each { start, end ->
            assert [start.minusDays(1), start, end.minusDays(1), end].collect { hoursAt(rules, it) } == [1, 0, 0, 1]
        }
    }

    /**
     * Zones with a summer time and a break in Ramadan, by the instant in each of 60 coming Hijri years where the break
     * and the summer time end together: 1 Shawwal at 02:00, which is 03:00 in summer.
     */
    static Map<Instant, List<String>> zonesWithEqualOnsets() {
        def year = HijrahDate.now().get(ChronoField.YEAR)
        (year + 1..year + 60).collectEntries {
            def end = hijri(it, 10, 1)
            def start = end.plusMonths(6)
            [end.atTime(2, 0).toInstant(ZoneOffset.UTC), [
                    observance('STANDARD', "${basic(end.minusYears(70))}T030000",
                            "RRULE:FREQ=YEARLY;BYMONTH=$end.monthValue;BYMONTHDAY=$end.dayOfMonth"),
                    observance('DAYLIGHT', "${basic(start.minusYears(70))}T020000",
                            "RRULE:FREQ=YEARLY;BYMONTH=$start.monthValue;BYMONTHDAY=$start.dayOfMonth"),
                    observance('STANDARD', "${basic(hijri(year - 5, 9, 1))}T030000", "RRULE:$RAMADAN"),
                    observance('DAYLIGHT', "${basic(hijri(year - 5, 10, 1))}T020000", "RRULE:$SHAWWAL")]]
        }
    }

    def 'a zone has one transition for the onsets of two observances at the same instant'() {
        expect:
        zonesWithEqualOnsets().each { onset, observances ->
            def instants = rules(*observances).transitions*.instant
            assert instants.count(onset) == 1
            assert instants == instants.toUnique().toSorted()
        }
    }

    def 'the first of two observances with an onset at the same instant applies until the next change'() {
        expect: 'the observance in force, in both orders'
        zonesWithEqualOnsets().each { onset, observances ->
            [observances, observances.reverse()].each {
                def timeZone = timeZone(*it)
                def rules = new ZoneRulesBuilder().vTimeZone(timeZone).build()
                def next = rules.nextTransition(onset.plusSeconds(1)).instant
                [onset, onset.plusSeconds(1), next.minusSeconds(1)].each {
                    def inForce = timeZone.getApplicableObservance(it)
                    assert rules.getOffset(it) == ZoneOffset.ofHours(inForce.name == 'DAYLIGHT' ? 1 : 0)
                }
            }
        }
    }

    def 'the first of two observances that change the standard offset on the same future date applies'() {
        given: 'two observances that do not change the wall offset, with a date at the same instant in ten years'
        def date = LocalDate.now().plusYears(10)
        def timeZone = timeZone(*[['+0100', '20000101T000000', 'T010000'], ['+0200', '19900101T000000', 'T020000']]
                .collect { offset, start, time -> """BEGIN:STANDARD
DTSTART:$start
TZOFFSETFROM:$offset
TZOFFSETTO:$offset
RDATE:${basic(date)}$time
END:STANDARD
""".toString() })
        def rules = new ZoneRulesBuilder().vTimeZone(timeZone).build()
        def instant = date.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC)

        expect:
        timeZone.getApplicableObservance(instant) == timeZone.observances.first()
        rules.getStandardOffset(instant) == ZoneOffset.ofHours(1)
    }
}
