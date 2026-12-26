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
import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.model.Component
import spock.lang.Specification

import java.time.Instant
import java.util.TimeZone

import static net.fortuna.ical4j.model.Property.FREEBUSY

class VFreeBusySpec extends Specification {
	
	ContentBuilder builder = new ContentBuilder()
	
	def 'verify freebusy result'() {
		setup:
		Calendar calendar = builder.calendar {
            prodid('-//Ben Fortuna//iCal4j 1.0//EN')
            version('2.0')
            vevent {
                uid('1')
                dtstamp()
                dtstart('20110919T150000Z')
                dtend('20110921T100000Z')
            }
		}
		
		expect:
		VFreeBusy request = builder.vfreebusy {
			uid('1')
			dtstamp()
			dtstart(periodStart)
			dtend(periodEnd)
			duration(dur)
		}
		
		VFreeBusy result = [request, calendar.getComponents()]
		println result
		
		where:
		periodStart			| periodEnd				| dur
		'20110919T000000Z'	| '20110919T173000Z'	| 'PT10M'
		'20110921T000000Z'	| '20110921T173000Z'	| 'PT10M'
	}

	def 'freebusy periods of a zoned event are resolved in the event timezone [#688]'() {
		setup: 'a daily 22:00-06:00 event in Europe/Berlin, under an unrelated default timezone'
		def originalDefault = TimeZone.default
		TimeZone.setDefault(TimeZone.getTimeZone(defaultTimeZone))
		Calendar calendar = nightShiftCalendar()

		when: 'busy time is requested for the night of an offset transition'
		VFreeBusy request = new VFreeBusy(Instant.parse(periodStart), Instant.parse(periodEnd))
		VFreeBusy reply = new VFreeBusy(request, calendar.getComponents(Component.VEVENT))

		then: 'the FREEBUSY period is the start and the end instant of the occurrence in UTC'
		reply.getProperties(FREEBUSY)*.value == expectedFreeBusy

		cleanup:
		TimeZone.setDefault(originalDefault)

		where:
		defaultTimeZone	| periodStart				| periodEnd					| expectedFreeBusy
		'UTC'			| '2024-03-30T12:00:00Z'	| '2024-03-31T12:00:00Z'	| ['20240330T210000Z/20240331T050000Z']
		'UTC'			| '2023-10-28T12:00:00Z'	| '2023-10-29T12:00:00Z'	| ['20231028T200000Z/20231029T040000Z']
		'Asia/Bangkok'	| '2024-03-30T12:00:00Z'	| '2024-03-31T12:00:00Z'	| ['20240330T210000Z/20240331T050000Z']
		'Asia/Bangkok'	| '2023-10-28T12:00:00Z'	| '2023-10-29T12:00:00Z'	| ['20231028T200000Z/20231029T040000Z']
		'Europe/Moscow'	| '2024-03-30T12:00:00Z'	| '2024-03-31T12:00:00Z'	| ['20240330T210000Z/20240331T050000Z']
		'Europe/Moscow'	| '2023-10-28T12:00:00Z'	| '2023-10-29T12:00:00Z'	| ['20231028T200000Z/20231029T040000Z']
	}

	def 'a zoned event is busy at the instants of its occurrence across an offset transition [#688]'() {
		setup: 'a daily 22:00-06:00 event in Europe/Berlin, under an unrelated default timezone'
		def originalDefault = TimeZone.default
		TimeZone.setDefault(TimeZone.getTimeZone(defaultTimeZone))
		Calendar calendar = nightShiftCalendar()

		expect: 'a point-in-time freebusy request matches the occurrence in progress at that instant'
		busyAt(calendar, Instant.parse(queryInstant)) == expectedBusy

		cleanup:
		TimeZone.setDefault(originalDefault)

		where:
		defaultTimeZone	| queryInstant				| expectedBusy
		'UTC'			| '2024-03-30T20:59:00Z'	| false
		'UTC'			| '2024-03-30T21:00:00Z'	| true
		'UTC'			| '2024-03-31T03:00:00Z'	| true
		'UTC'			| '2024-03-31T03:59:00Z'	| true
		'Asia/Bangkok'	| '2024-03-30T20:59:00Z'	| false
		'Asia/Bangkok'	| '2024-03-30T21:00:00Z'	| true
		'Asia/Bangkok'	| '2024-03-31T03:00:00Z'	| true
		'Asia/Bangkok'	| '2024-03-31T03:59:00Z'	| true
		'Europe/Moscow'	| '2024-03-30T20:59:00Z'	| false
		'Europe/Moscow'	| '2024-03-30T21:00:00Z'	| true
		'Europe/Moscow'	| '2024-03-31T03:00:00Z'	| true
		'Europe/Moscow'	| '2024-03-31T03:59:00Z'	| true
	}

	def 'overlapping zoned and UTC events are combined into one busy period in UTC [#688]'() {
		setup: 'a zoned event and a UTC event that overlap, under an unrelated default timezone'
		def originalDefault = TimeZone.default
		TimeZone.setDefault(TimeZone.getTimeZone(defaultTimeZone))
		Calendar calendar = mixedZonedAndUtcCalendar()

		when: 'busy time is requested for a range covering both events'
		VFreeBusy request = new VFreeBusy(Instant.parse(periodStart), Instant.parse(periodEnd))
		VFreeBusy reply = new VFreeBusy(request, calendar.getComponents(Component.VEVENT))

		then: 'the combined period keeps the zoned start instant and the UTC end instant'
		reply.getProperties(FREEBUSY)*.value == expectedFreeBusy

		cleanup:
		TimeZone.setDefault(originalDefault)

		where:
		defaultTimeZone	| periodStart				| periodEnd					| expectedFreeBusy
		'UTC'			| '2024-03-30T12:00:00Z'	| '2024-03-31T12:00:00Z'	| ['20240330T210000Z/20240331T080000Z']
		'Asia/Bangkok'	| '2024-03-30T12:00:00Z'	| '2024-03-31T12:00:00Z'	| ['20240330T210000Z/20240331T080000Z']
		'Europe/Moscow'	| '2024-03-30T12:00:00Z'	| '2024-03-31T12:00:00Z'	| ['20240330T210000Z/20240331T080000Z']
	}

	/**
	 * The calendar from #688: a daily event from 22:00 to 06:00, which spans eight hours of a normal night,
	 * but only seven hours on 2024-03-30, the night of the Berlin spring transition.
	 */
	private Calendar nightShiftCalendar() {
		builder.calendar {
			prodid('-//Ben Fortuna//iCal4j 1.0//EN')
			version('2.0')
			vevent {
				uid('1')
				dtstamp('20240403T074328Z')
				dtstart('20220309T220000', parameters: parameters { tzid_ 'Europe/Berlin' })
				dtend('20220310T060000', parameters: parameters { tzid_ 'Europe/Berlin' })
				rrule('FREQ=DAILY')
			}
		}
	}

	/**
	 * A TZID event and a UTC event that overlap on the morning of the Berlin spring transition, as when a
	 * freebusy reply combines the periods of differently labelled events into one.
	 */
	private Calendar mixedZonedAndUtcCalendar() {
		builder.calendar {
			prodid('-//Ben Fortuna//iCal4j 1.0//EN')
			version('2.0')
			vevent {
				uid('1')
				dtstamp('20240101T000000Z')
				dtstart('20240330T220000', parameters: parameters { tzid_ 'Europe/Berlin' })
				dtend('20240331T070000', parameters: parameters { tzid_ 'Europe/Berlin' })
			}
			vevent {
				uid('2')
				dtstamp('20240101T000000Z')
				dtstart('20240331T040000Z')
				dtend('20240331T080000Z')
			}
		}
	}

	/**
	 * Asks for the busy time at a single instant, as a freebusy request of zero length does.
	 */
	private static boolean busyAt(Calendar calendar, Instant instant) {
		VFreeBusy request = new VFreeBusy(instant, instant.plusNanos(1))
		!new VFreeBusy(request, calendar.getComponents(Component.VEVENT)).getProperties(FREEBUSY).empty
	}
}
