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

package net.fortuna.ical4j.validate


import net.fortuna.ical4j.groovy.builder.ContentBuilder
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.property.DtStamp
import net.fortuna.ical4j.model.property.Uid
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Specification

class ComponentValidatorTest extends Specification {

    ContentBuilder builder = new ContentBuilder()

    def setup() {
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION, false)
    }

    def cleanup() {
        CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION)
    }

    def 'a duplicated required property is reported once, not twice (#692)'() {
        given: 'a VEVENT with two DTSTAMP properties'
        def event = builder.vevent {
            uid '1'
            dtstamp()
            dtstart '20240101T100000Z'
            summary 'Duplicate DTSTAMP'
        }
        event.add(new DtStamp())

        when: 'the component is validated'
        def result = event.validate()

        then: 'exactly one entry mentions DTSTAMP'
        result.hasErrors()
        result.entries.count { it.message.contains('DTSTAMP') } == 1
    }

    def 'duplicate UID is reported once for #component (#692)'() {
        given: 'a component with two UID properties'
        def c = builder."$component" {
            uid '1'
            dtstamp()
            dtstart '20240101T100000Z'
            dtend '20240101T110000Z'
        }
        c.add(new Uid('2'))

        when: 'the component is validated'
        def result = c.validate()

        then: 'exactly one entry mentions UID'
        result.entries.count { it.message.contains('UID') } == 1

        where:
        component << ['vevent', 'vfreebusy', 'vavailability']
    }

    def 'calendar validation checks #action in #parent with #properties and method #methodName'() {
        given:
        def lines = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Example//EN']
        if (methodName) {
            lines << "METHOD:$methodName"
        }
        lines.addAll(["BEGIN:$parent", 'UID:1', 'DTSTAMP:20260101T120000Z', 'DTSTART:20260102T120000Z',
                      'SUMMARY:Meeting', 'ORGANIZER:mailto:organizer@example.org', 'PRIORITY:5',
                      'BEGIN:VALARM', action, 'TRIGGER:-PT15M'])
        lines.addAll(properties)
        lines.addAll(['END:VALARM', "END:$parent", 'END:VCALENDAR'])
        def calendar = new CalendarBuilder().build(new StringReader(lines.join('\r\n') + '\r\n'))

        when:
        def result = calendar.validate()

        then:
        result.hasErrors() == (error != null)
        result.entries.size() == (error ? 1 : 0)
        result.entries.every { it.context == 'VALARM' && it.message.contains(error) }

        where:
        parent   | methodName | action                     | properties                              | error
        'VEVENT' | null       | 'ACTION:DISPLAY'           | []                                      | 'DESCRIPTION'
        'VTODO'  | null       | 'ACTION:EMAIL'             | ['DESCRIPTION:Body', 'SUMMARY:Subject'] | 'ATTENDEE'
        'VEVENT' | 'PUBLISH'  | 'ACTION:AUDIO'             | ['REPEAT:2']                            | 'DURATION'
        'VTODO'  | 'PUBLISH'  | 'ACTION;X-ID=test:display' | []                                      | 'DESCRIPTION'
        'VTODO'  | 'PUBLISH'  | 'ACTION:DISPLAY'           | ['DESCRIPTION:Reminder']                | null
        'VEVENT' | null       | 'ACTION:DISPLAY'           | ['DESCRIPTION:One', 'DESCRIPTION:Two']  | 'DESCRIPTION'
        'VEVENT' | null       | 'ACTION:AUDIO'             | ['REPEAT:1', 'REPEAT:2']                | 'REPEAT'
        'VTODO'  | null       | 'ACTION:X-CUSTOM'          | ['SUMMARY:One', 'SUMMARY:Two']          | 'SUMMARY'
    }

    def 'a nested #child is reported as not applicable for #parent'() {
        given: 'a calendar with a #child nested in a #parent'
        def lines = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Example//EN', "BEGIN:$parent"]
        lines.addAll(parentContent)
        lines.addAll(["BEGIN:$child", 'UID:nested', 'DTSTAMP:20260101T120000Z', 'DTSTART:20260102T120000Z',
                      "END:$child", "END:$parent", 'END:VCALENDAR'])
        def calendar = new CalendarBuilder().build(new StringReader(lines.join('\r\n') + '\r\n'))

        expect: 'the nested component is written back out'
        calendar.toString().contains("BEGIN:$child")

        and: 'validation reports it against the parent'
        calendar.validate().entries.count {
            it.context == parent && it.message == "Sub-component [$child] is not applicable for $parent"
        } == 1

        where:
        parent          | child      | parentContent
        'VEVENT'        | 'VEVENT'   | ['UID:1', 'DTSTAMP:20260101T120000Z', 'DTSTART:20260102T120000Z']
        'VTODO'         | 'VJOURNAL' | ['UID:1', 'DTSTAMP:20260101T120000Z']
        'VAVAILABILITY' | 'VEVENT'   | ['UID:1', 'DTSTAMP:20260101T120000Z']
        'VTIMEZONE'     | 'VEVENT'   | ['TZID:Test/Zone', 'BEGIN:STANDARD', 'DTSTART:19700101T000000',
                                        'TZOFFSETFROM:+0000', 'TZOFFSETTO:+0000', 'END:STANDARD']
    }

    def 'a #child sub-component of #parent is not reported'() {
        given: 'a calendar with a #child in a #parent'
        def lines = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Example//EN', "BEGIN:$parent"]
        lines.addAll(parentContent)
        lines.addAll(["END:$parent", 'END:VCALENDAR'])
        def calendar = new CalendarBuilder().build(new StringReader(lines.join('\r\n') + '\r\n'))

        expect: 'no sub-component is reported'
        calendar.validate().entries.every { !it.message.startsWith('Sub-component [') }

        where:
        parent          | child      | parentContent
        'VEVENT'        | 'VALARM'   | ['UID:1', 'DTSTAMP:20260101T120000Z', 'DTSTART:20260102T120000Z',
                                        'BEGIN:VALARM', 'ACTION:DISPLAY', 'DESCRIPTION:Reminder', 'TRIGGER:-PT15M',
                                        'END:VALARM']
        'VEVENT'        | 'VLOCATION'| ['UID:1', 'DTSTAMP:20260101T120000Z', 'DTSTART:20260102T120000Z',
                                        'BEGIN:VLOCATION', 'UID:loc', 'NAME:Room 1', 'END:VLOCATION']
        'VAVAILABILITY' | 'AVAILABLE'| ['UID:1', 'DTSTAMP:20260101T120000Z',
                                        'BEGIN:AVAILABLE', 'UID:av', 'DTSTAMP:20260101T120000Z',
                                        'DTSTART:20260102T120000Z', 'DTEND:20260102T130000Z', 'END:AVAILABLE']
        'VTIMEZONE'     | 'DAYLIGHT' | ['TZID:Test/Zone2', 'BEGIN:DAYLIGHT', 'DTSTART:19700101T000000',
                                        'TZOFFSETFROM:+0000', 'TZOFFSETTO:+0100', 'END:DAYLIGHT']
    }
}
