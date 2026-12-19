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
import java.time.temporal.Temporal

/**
 * Regression tests for the fourth batch of findings from the contributed fuzz harnesses (recurrence crashes).
 */
class FuzzFindingsBatch4Spec extends Specification {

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

    // recur-subdaily-freq-date-seed-unsupportedtemporaltypeexception
    def 'a sub-daily rule on a DATE seed is rejected as an invalid rule'() {
        given:
        Recur<LocalDate> recur = new Recur<>(rule)
        def seed = LocalDate.of(1981, 8, 7)

        when:
        recur.getDates(seed, seed, seed.plusMonths(1))

        then:
        def e = thrown(IllegalArgumentException)
        e.message == 'Invalid temporal type for this rule'

        when:
        recur.getNextDate(seed, seed)

        then:
        thrown(IllegalArgumentException)

        where:
        rule << ['FREQ=SECONDLY', 'FREQ=MINUTELY', 'FREQ=HOURLY;COUNT=3']
    }

    def 'a daily rule on a DATE seed is unaffected'() {
        expect:
        new Recur<LocalDate>('FREQ=DAILY;COUNT=3').getDates(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 1, 1),
                LocalDate.of(2024, 2, 1)).size() == 3
    }

    // recurdatespliterator-subdaily-rule-date-window-unsupportedtemporaltypeexception
    def 'a sub-daily rule can be expanded over a date-only window'() {
        given:
        Recur<LocalDateTime> recur = new Recur<>(rule)

        when:
        def dates = recur.getDates(LocalDateTime.parse('2017-11-28T15:00'), LocalDate.parse('2017-11-29'),
                LocalDate.parse('2017-11-30'))

        then:
        dates.size() == expected
        dates.first() == LocalDateTime.parse(first)

        // Recur#getDates includes the end of the window
        where:
        rule                       | expected    | first
        'FREQ=HOURLY'              | 25          | '2017-11-29T00:00'
        'FREQ=MINUTELY'            | 24 * 60 + 1 | '2017-11-29T00:00'
        'FREQ=HOURLY;INTERVAL=12'  | 2           | '2017-11-29T03:00'
        'FREQ=HOURLY;INTERVAL=30'  | 1           | '2017-11-29T21:00'
    }

    def 'an hourly event can be expanded for a date-only period'() {
        given:
        def e = event('''
DTSTART:20171128T150000
RRULE:FREQ=HOURLY
''')

        expect:
        e.calculateRecurrenceSet(new Period<>(LocalDate.parse('2017-11-29'), LocalDate.parse('2017-11-30'))).size() == 24
    }

    // recurrenceset-date-dtstart-datetime-dtend-unsupportedtemporaltypeexception
    def 'a DATE DTSTART with a DATE-TIME DTEND can be expanded'() {
        given:
        def e = event("""
DTSTART;VALUE=DATE:19900101
DTEND:${dtend}
""")

        when:
        def set = e.calculateRecurrenceSet(new Period<>(LocalDate.parse('1989-12-31'), LocalDate.parse('1990-01-03')))

        then:
        set.size() == 1

        where:
        dtend << ['19900101T120000Z', '19900102T120000', '19900101T000000']
    }

    def 'the difference between a DATE and a DATE-TIME is in whole days'() {
        expect:
        TemporalAmountAdapter.between(LocalDate.of(1990, 1, 1), end).duration == java.time.Period.ofDays(days)

        where:
        end                                                                | days
        LocalDateTime.parse('1990-01-03T12:00')                            | 2
        Instant.parse('1990-01-02T12:00:00Z')                              | 1
        ZonedDateTime.parse('1990-01-05T01:00+10:30[Australia/Lord_Howe]') | 4
    }

    // recurrenceset-date-start-time-duration-unsupportedtemporaltypeexception
    def 'a DATE occurrence with a time-based duration can be expanded'() {
        given:
        def e = event("""
DTSTART${dtstart}
DURATION:${duration}
${extra}
""")
        def window = new Period<>(LocalDateTime.parse('2010-08-01T00:00'), LocalDateTime.parse('2010-08-10T00:00'))

        when:
        def set = e.calculateRecurrenceSet(window)

        then:
        set.size() == expected

        where:
        dtstart                 | duration | extra                        | expected
        ':20100804T150000'      | 'PT1H'   | 'RDATE;VALUE=DATE:20100805'  | 2
        ';VALUE=DATE:20100804'  | 'PT90M'  | 'RRULE:FREQ=DAILY;COUNT=3'   | 3
        ';VALUE=DATE:20100804'  | 'P2DT3H' | 'COMMENT:x'                  | 1
    }

    def 'a DATE start with a time-based duration ends on the day the duration reaches'() {
        expect:
        new Period<Temporal>(LocalDate.of(2024, 1, 1), Duration.parse(duration)).end == LocalDate.parse(end)

        where:
        duration   | end
        'PT1H'     | '2024-01-02'
        'PT24H'    | '2024-01-02'
        'PT25H'    | '2024-01-03'
        'P2DT3H'   | '2024-01-04'
        'PT0S'     | '2024-01-01'
        '-PT1H'    | '2024-01-01'
    }

    def 'a date-valued RDATE period with a time-based duration parses'() {
        expect:
        PeriodList.parse('20240101/PT1H').periods.first().end == LocalDate.of(2024, 1, 2)
    }

    // recur-byweekno-japanese-chronology-unsupportedtemporaltypeexception
    def 'BYWEEKNO does not depend on a Japanese chronology'() {
        given:
        def original = Locale.default

        when:
        Locale.setDefault(Locale.forLanguageTag('ja-JP-u-ca-japanese'))
        def recur = new Recur<Temporal>('FREQ=YEARLY;BYWEEKNO=20')

        then:
        recur.weekNoList == new NumberList('20')

        when:
        new Recur<Temporal>('RSCALE=JAPANESE;FREQ=YEARLY;BYWEEKNO=20')

        then:
        noExceptionThrown()

        cleanup:
        Locale.setDefault(original)
    }

    def 'an out-of-range BYWEEKNO is still rejected under a Japanese chronology'() {
        given:
        def original = Locale.default
        Locale.setDefault(Locale.forLanguageTag('ja-JP-u-ca-japanese'))

        when:
        new Recur<Temporal>('FREQ=YEARLY;BYWEEKNO=54')

        then:
        thrown(IllegalArgumentException)

        cleanup:
        Locale.setDefault(original)
    }
}
