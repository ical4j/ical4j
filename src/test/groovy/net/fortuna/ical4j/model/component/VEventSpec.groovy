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
package net.fortuna.ical4j.model.component


import net.fortuna.ical4j.groovy.builder.ContentBuilder
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.CalendarDateFormat
import net.fortuna.ical4j.model.Period
import spock.lang.Specification

import java.time.*
import java.time.temporal.ChronoUnit
import java.time.temporal.UnsupportedTemporalTypeException

import static net.fortuna.ical4j.model.CalendarDateFormat.UTC_DATE_TIME_FORMAT

class VEventSpec extends Specification {
	
	ContentBuilder builder = new ContentBuilder()

	def 'repeated weekdays preserve the full event recurrence set'() {
		given:
		def text = [
				'BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Recurrence test//EN',
				'BEGIN:VEVENT', 'UID:repeated-weekdays', 'DTSTAMP:20080101T000000Z',
				'DTSTART:20080115T090000Z', 'RRULE:FREQ=WEEKLY;COUNT=12;BYDAY=TU,TH,TU',
				'END:VEVENT', 'END:VCALENDAR', ''
		].join('\r\n')
		VEvent event = new CalendarBuilder().build(new StringReader(text)).components[0]
		def period = new Period(OffsetDateTime.parse('2008-01-01T00:00:00Z'),
				OffsetDateTime.parse('2009-01-01T00:00:00Z'))

		when:
		def starts = event.calculateRecurrenceSet(period).collect { it.start }.sort()

		then:
		starts == ['2008-01-15', '2008-01-17', '2008-01-22', '2008-01-24',
				'2008-01-29', '2008-01-31', '2008-02-05', '2008-02-07',
				'2008-02-12', '2008-02-14', '2008-02-19', '2008-02-21'].collect {
			OffsetDateTime.parse("${it}T09:00:00Z")
		}
	}

	def 'build event with location'() {
		setup:
		def calendar = builder.calendar {
			prodid('-//Ben Fortuna//iCal4j 1.0//EN')
			version('2.0')
			vevent {
				uid('1')
				dtstamp()
				dtstart('20110919T150000Z')
				dtend('20110921T100000Z')
				vlocation {
					uid '1'
				}
			}
		}

		expect:
		calendar.getComponents()[0].getComponents().size() == 1
	}

	def 'build event with location and resource'() {
		setup:
		def calendar = builder.calendar {
			prodid('-//Ben Fortuna//iCal4j 1.0//EN')
			version('2.0')
			vevent {
				uid('1')
				dtstamp()
				dtstart('20110919T150000Z')
				dtend('20110921T100000Z')
				vlocation {
					uid '1-1'
				}
				vresource {
					uid '1-2'
				}
			}
		}

		expect:
		calendar.getComponents()[0].getComponents().size() == 2
	}

	def 'build event with specific timezone'() {
		setup:
		ZonedDateTime startDate = ZonedDateTime.of(2023, 11, 15, 8, 30, 0,
				0, ZoneId.of("America/Sao_Paulo"))
		ZonedDateTime endDate = startDate.plusHours(1)

		expect: 'creating a new event matched expected'
		new VEvent(startDate, endDate, "Metting") as String ==~ /BEGIN:VEVENT\r
DTSTAMP:\d{8}T\d{6}Z\r
DTSTART;TZID=America\/Sao_Paulo:20231115T083000\r
DTEND;TZID=America\/Sao_Paulo:20231115T093000\r
SUMMARY:Metting\r
END:VEVENT\r
/
	}

	def 'test recurrence calculation'() {
		given: 'a calendar definition'
		def caldef = '''BEGIN:VCALENDAR\r
PRODID:Test\r
VERSION:2.0\r
DESCRIPTION:\r
BEGIN:VEVENT\r
DTSTAMP:20230627T162831Z\r
DTSTART:20240626T220000Z\r
RRULE:FREQ=MONTHLY;COUNT=4;INTERVAL=3;BYDAY=SU;BYHOUR=4;BYMINUTE=0;BYSECOND=0\r
TZID:Europe/Brussels\r
SUMMARY:\r
UID:e413d780-14f6-11ee-b3ec-8db540d255bf\r
END:VEVENT\r
END:VCALENDAR\r\n'''

		when: 'calculating recurrences for a given period'
		def cal = new CalendarBuilder().build(new StringReader(caldef))
		def event = cal.getComponent('VEVENT')
		def period = new Period(OffsetDateTime.of(LocalDate.of(2024, 6, 28).atStartOfDay(),
				ZoneOffset.UTC), ChronoUnit.MILLENNIA.duration)

		def recurrenceSet = event.orElseThrow().calculateRecurrenceSet(period)

		then: 'the result matches expected'
		recurrenceSet as String == '[20240630T040000Z/PT0S, 20240901T040000Z/PT0S, 20240908T040000Z/PT0S, 20240915T040000Z/PT0S]'
	}

    def 'test consumed time for non-recurring event'() {
        given: 'a non-recurring event'
        def event = builder.vevent {
            uid '1'
            dtstamp()
            dtstart '20240101T100000Z'
            dtend '20240101T110000Z'
            summary 'Test Event'
        }

        expect: 'the consumed time for a given period is as expected'
        event.getConsumedTime(new Period(
                UTC_DATE_TIME_FORMAT.parse("20240101T090000Z"),
                UTC_DATE_TIME_FORMAT.parse("20240101T120000Z")
        )).get(0).duration == Duration.ofHours(1)

        and: 'the consumed time for a non-overlapping period is zero'
        event.getConsumedTime(new Period(
                UTC_DATE_TIME_FORMAT.parse("20240101T110000Z"),
                UTC_DATE_TIME_FORMAT.parse("20240101T120000Z")
        )).empty
    }

    def 'recurrence set of a date-time event over a date-only period (#736)'() {
        given: 'a recurring date-time event'
        def event = builder.vevent {
            uid '1'
            dtstamp()
            dtstart '20140629T100000Z'
            dtend '20140629T110000Z'
            rrule 'FREQ=MONTHLY;COUNT=3'
            summary 'Monthly'
        }

        when: 'the recurrence set is calculated over a period with DATE bounds'
        def periods = event.calculateRecurrenceSet(new Period<>(LocalDate.parse('2014-06-29'), LocalDate.parse('2015-06-30')))

        then: 'no exception is thrown and every instance is returned'
        notThrown(UnsupportedTemporalTypeException)
        periods.collect { Instant.from(it.start) }.sort() == [
                Instant.parse('2014-06-29T10:00:00Z'),
                Instant.parse('2014-07-29T10:00:00Z'),
                Instant.parse('2014-08-29T10:00:00Z')]
    }

    def 'zero-duration event is included when the period starts at its start (#82)'() {
        given: 'an event with no duration'
        def event = builder.vevent {
            uid '1'
            dtstamp()
            dtstart '20160520T200000Z'
            dtend '20160520T200000Z'
            summary 'Instant'
        }

        expect: 'the event is found when the query period starts exactly at its start'
        event.calculateRecurrenceSet(new Period(
                UTC_DATE_TIME_FORMAT.parse('20160520T200000Z'),
                UTC_DATE_TIME_FORMAT.parse('20160520T210000Z'))).size() == 1

        and: 'when the query period strictly contains it'
        event.calculateRecurrenceSet(new Period(
                UTC_DATE_TIME_FORMAT.parse('20160520T190000Z'),
                UTC_DATE_TIME_FORMAT.parse('20160520T210000Z'))).size() == 1

        and: 'but not when the query period ends exactly at its start (half-open range)'
        event.calculateRecurrenceSet(new Period(
                UTC_DATE_TIME_FORMAT.parse('20160520T190000Z'),
                UTC_DATE_TIME_FORMAT.parse('20160520T200000Z'))).empty
    }
}
