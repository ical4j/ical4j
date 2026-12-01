/**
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
package net.fortuna.ical4j

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.*
import net.fortuna.ical4j.model.component.VEvent
import spock.lang.Specification

import java.time.*

/**
 * Regression tests for the fifth batch of findings from the contributed fuzz harnesses (recurrence semantics).
 */
class FuzzFindingsBatch5Spec extends Specification {

    static VEvent event(String props) {
        def ics = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
BEGIN:VEVENT
UID:master@test
DTSTAMP:20240101T000000Z
${props.trim()}
END:VEVENT
END:VCALENDAR
""".replace('\n', '\r\n')
        new CalendarBuilder().build(new StringReader(ics)).getComponent(Component.VEVENT).get()
    }

    // recur-subdaily-freq-dst-fall-back-duplicate-instance
    def 'a sub-daily rule keeps both instances of a repeated hour'() {
        given:
        Recur<ZonedDateTime> recur = new Recur<>(rule)
        def seed = ZonedDateTime.of(2026, 10, 24, 21, 0, 0, 0, ZoneId.of('Europe/Paris'))

        when:
        def dates = recur.getDates(seed, seed, seed.plusHours(10))

        then:
        dates.size() == dates.toSet().size()
        dates*.toInstant() == (0..expected).collect { seed.toInstant().plusSeconds(step * it) }

        where:
        rule                         | step | expected
        'FREQ=HOURLY'                | 3600 | 10
        'FREQ=MINUTELY;INTERVAL=30'  | 1800 | 20
        'FREQ=HOURLY;COUNT=7'        | 3600 | 6
    }

    def 'an hourly rule with BYMINUTE expands within each instance of a repeated hour'() {
        given:
        Recur<ZonedDateTime> recur = new Recur<>('FREQ=HOURLY;BYMINUTE=0,30')
        def paris = ZoneId.of('Europe/Paris')
        def seed = ZonedDateTime.of(2026, 10, 25, 1, 0, 0, 0, paris)

        expect:
        recur.getDates(seed, seed, seed.plusHours(3))*.toOffsetDateTime()*.toString() == [
                '2026-10-25T01:00+02:00', '2026-10-25T01:30+02:00',
                '2026-10-25T02:00+02:00', '2026-10-25T02:30+02:00',
                '2026-10-25T02:00+01:00', '2026-10-25T02:30+01:00',
                '2026-10-25T03:00+01:00']
    }

    def 'a daily rule still resolves a repeated local time to the earlier offset'() {
        given:
        Recur<ZonedDateTime> recur = new Recur<>('FREQ=DAILY;COUNT=3')
        def seed = ZonedDateTime.of(2026, 10, 24, 2, 30, 0, 0, ZoneId.of('Europe/Paris'))

        expect:
        recur.getDates(seed, seed, seed.plusDays(3))[1].offset == ZoneOffset.ofHours(2)
    }

    def 'an hourly event in a DST zone has one occurrence per elapsed hour across a fall-back'() {
        given:
        def e = event('''
DTSTART;TZID=Europe/Paris:20261024T210000
RRULE:FREQ=HOURLY
''')
        def start = ZonedDateTime.parse('2026-10-25T00:00+02:00[Europe/Paris]')

        expect:
        e.calculateRecurrenceSet(new Period<>(start, start.plusHours(5))).size() == 5
    }

    // recur-getnextdate-count-repeated-candidates-differs-from-getdates
    def 'getNextDate and getDates count the same occurrences when periods repeat a candidate'() {
        given:
        Recur<OffsetDateTime> recur = new Recur<>('FREQ=MONTHLY;BYWEEKNO=8,23,16;COUNT=51')
        def seed = OffsetDateTime.parse('2012-01-22T15:00Z')
        def from = OffsetDateTime.parse(start)

        when:
        def next = recur.getNextDate(seed, from)
        def first = recur.getDates(seed, from.plusSeconds(1), seed.plusYears(100), 1)

        then:
        next == first.find()
        next == (expected ? OffsetDateTime.parse(expected) : null)

        where:
        start                    | expected
        '2018-12-09T19:18:38Z'   | '2019-02-22T15:00Z'
        '2012-01-01T00:00:00Z'   | '2012-02-22T15:00Z'
    }

    def 'a repeated candidate is one occurrence of a counted rule'() {
        given:
        Recur<OffsetDateTime> recur = new Recur<>('FREQ=MONTHLY;BYWEEKNO=8,23,16;COUNT=5')
        def seed = OffsetDateTime.parse('2012-01-22T15:00Z')

        when:
        def dates = recur.getDates(seed, seed, seed.plusYears(10))

        then:
        dates.size() == 5
        dates.toSet().size() == 5
    }

    // recurrenceset-exrule-exclusion-compares-whole-periods
    def 'EXRULE excludes an occurrence by its start, as EXDATE does'() {
        given:
        def e = event("""
DTSTART:${dtstart}
DTEND:${dtend}
${rdate}
${exclusion}
""")

        expect:
        e.calculateRecurrenceSet(new Period<>(LocalDate.parse('1999-04-04'), LocalDate.parse('1999-04-05'))).isEmpty()

        // a floating DTSTART compares with a DATE without depending on the default time zone
        where:
        dtstart            | dtend              | rdate                                       | exclusion
        '19990404T000000'  | '19990404T010000'  | 'RDATE;VALUE=DATE:19990404'                 | 'EXDATE:19990404T000000'
        '19990404T000000'  | '19990404T010000'  | 'RDATE;VALUE=DATE:19990404'                 | 'EXRULE:FREQ=YEARLY'
        '19990404T000000Z' | '19990404T010000Z' | 'RDATE;VALUE=PERIOD:19990404T000000Z/PT2H'  | 'EXRULE:FREQ=YEARLY'
        '19990404T000000Z' | '19990404T010000Z' | 'RDATE:19990404T000000Z'                    | 'EXRULE:FREQ=YEARLY'
    }

    def 'EXRULE leaves occurrences that start at other times'() {
        given:
        def e = event('''
DTSTART:19990404T000000Z
RRULE:FREQ=DAILY;COUNT=4
EXRULE:FREQ=DAILY;INTERVAL=2
''')

        expect:
        e.calculateRecurrenceSet(new Period<>(LocalDate.parse('1999-04-01'), LocalDate.parse('1999-04-10')))
                *.start*.toString() == ['1999-04-05T00:00Z', '1999-04-07T00:00Z']
    }

    // recur-yearly-bymonth-byyearday-date-outside-bymonth
    def 'BYMONTH limits the year days of a YEARLY rule'() {
        expect:
        new Recur<LocalDate>(rule).getDates(LocalDate.of(2025, 1, 1), LocalDate.of(2025, 1, 1),
                LocalDate.of(2026, 12, 31)) == expected.collect { LocalDate.parse(it) }

        where:
        rule                                         | expected
        'FREQ=YEARLY;BYMONTH=1;BYYEARDAY=-161'       | []
        'FREQ=YEARLY;BYMONTH=7;BYYEARDAY=-161'       | ['2025-07-24', '2026-07-24']
        'FREQ=YEARLY;BYMONTH=1,7;BYYEARDAY=1,-161'   | ['2025-01-01', '2025-07-24', '2026-01-01', '2026-07-24']
        'FREQ=YEARLY;BYYEARDAY=1,-161'               | ['2025-01-01', '2025-07-24', '2026-01-01', '2026-07-24']
    }

    def 'BYMONTH limits the week days of a YEARLY BYWEEKNO rule'() {
        // week 22 of 2025 runs from Monday 26 May to Sunday 1 June
        expect:
        new Recur<LocalDate>('FREQ=YEARLY;BYMONTH=5;BYWEEKNO=22;BYDAY=MO,TU,WE,TH,FR,SA,SU')
                .getDates(LocalDate.of(2025, 3, 1), LocalDate.of(2025, 3, 1), LocalDate.of(2025, 12, 31)) ==
                (26..31).collect { LocalDate.of(2025, 5, it) }
    }
}
