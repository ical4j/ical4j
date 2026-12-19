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

import net.fortuna.ical4j.agent.VEventUserAgent
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.data.ParserException
import net.fortuna.ical4j.model.*
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.parameter.DelegatedTo
import net.fortuna.ical4j.model.parameter.Member
import net.fortuna.ical4j.model.property.*
import net.fortuna.ical4j.transform.compliance.Rfc5545Transformer
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Specification

/**
 * Regression tests for the seventh batch of findings from the contributed fuzz harnesses (property values).
 */
class FuzzFindingsBatch7Spec extends Specification {

    static String ics(String props, String header = '') {
        """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
${header.trim()}
BEGIN:VEVENT
UID:1@example.com
DTSTAMP:20250101T000000Z
${props.trim()}
END:VEVENT
END:VCALENDAR
""".replaceAll('\n\n', '\n').replace('\n', '\r\n')
    }

    static Calendar parse(String props, String header = '') {
        new CalendarBuilder().build(new StringReader(ics(props, header)))
    }

    static VEvent event(String props) {
        parse(props).getComponent(Component.VEVENT).get()
    }

    def cleanup() {
        CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING)
    }

    // attach-unsupported-encoding-drops-value
    def 'an ATTACH with an encoding that has no binary decoder keeps its value as a URI'() {
        given:
        Attach attach = event("ATTACH;ENCODING=${encoding}:${value}").getRequiredProperty(Property.ATTACH)

        expect:
        attach.uri == URI.create(value)
        attach.binary == null
        attach.value == value
        attach.toString() == "ATTACH;ENCODING=${encoding}:${value}\r\n"

        where:
        encoding | value
        '8BIT'   | 'https://example.com/agenda.pdf'
        '7BIT'   | 'https://example.com/agenda.pdf'
        '8BIT'   | ''
    }

    def 'an ATTACH with BASE64 encoding is still binary'() {
        given:
        Attach attach = event('ATTACH;ENCODING=BASE64;VALUE=BINARY:aGVsbG8=').getRequiredProperty(Property.ATTACH)

        expect:
        attach.uri == null
        new String(attach.binaryData, 'UTF-8') == 'hello'
        attach.value == 'aGVsbG8='
    }

    // compliance-transformer-duplicate-status-keeps-last-occurrence
    def 'the compliance transformer keeps the first of duplicate STATUS properties'() {
        given:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)
        def calendar = parse('''
DTSTART:20250101T100000Z
STATUS:CONFIRMED
STATUS:CANCELLED
''')
        VEvent event = calendar.getComponent(Component.VEVENT).get()
        def before = event.getRequiredProperty(Property.STATUS).value

        when:
        new Rfc5545Transformer().apply(calendar)

        then:
        event.getProperties(Property.STATUS)*.value == [before]
        before == 'CONFIRMED'
        !event.validate().hasErrors()
    }

    // calendar-tostring-tzid-date-list-unparseable-value-datetimeparseexception
    def 'a value that is not a date-time is rejected when a TZID is parsed strictly'() {
        when:
        parse(props)

        then:
        thrown(ParserException)

        where:
        props << ['DTSTART:20250101T100000Z\nEXDATE;TZID=Europe/Paris:garbage',
                  'DTSTART:20250101T100000Z\nEXDATE;TZID=Europe/Paris:20051321T093000',
                  'DTSTART:20250101T100000Z\nEXDATE;TZID=Europe/Paris:20050426T100000/20050426T110000',
                  'DTSTART;TZID=Europe/Paris:2005',
                  'DTSTART;TZID=Europe/Paris:20050228T086000',
                  'DTSTART;TZID=Europe/Paris;VALUE=DATE:20051111:Peace Memorial Ceremony']
    }

    def 'a value parsed leniently for its TZID is written back as it was parsed'() {
        given:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)
        def calendar = parse("DTSTART:20250101T100000Z\n${prop}")

        when:
        def output = calendar.toString()

        then:
        output.contains("${prop}\r\n")

        where:
        prop << ['EXDATE;TZID=Europe/Paris:garbage', 'RECURRENCE-ID;TZID=Europe/Paris:garbage']
    }

    def 'a valid value with a TZID still parses strictly'() {
        expect:
        event('DTSTART;TZID=Europe/Paris:20250101T100000\nEXDATE;TZID=Europe/Paris:20250102T100000')
                .getRequiredProperty(Property.DTSTART).value == '20250101T100000'
    }

    def 'a date with a TZID, as Google Calendar writes all-day events, still parses strictly'() {
        when:
        def calendar = parse('DTSTART;TZID=America/Los_Angeles:20041225')

        then:
        calendar.toString().contains('DTSTART;TZID=America/Los_Angeles:20041225\r\n')
    }

    def 'validation reports VALUE=DATE with a date-time value'() {
        given:
        DtStart<?> dtStart = event('DTSTART;VALUE=DATE:20120318T100000').getRequiredProperty(Property.DTSTART)

        expect:
        dtStart.validate().entries*.message == ['DTSTART value [20120318T100000] does not match VALUE=DATE']
    }

    // dateproperty-validate-unresolvable-tzid-throws-datetimeexception
    def 'validation reports an unresolvable TZID instead of throwing'() {
        given:
        def calendar = parse('''
DTSTART;TZID=Unknown/Zone:20250917T122000
ORGANIZER:mailto:organizer@example.com
ATTENDEE;PARTSTAT=NEEDS-ACTION:mailto:attendee@example.com
SUMMARY:Meeting
''', 'METHOD:REQUEST')
        DtStart<?> dtStart = calendar.getComponent(Component.VEVENT).get().getRequiredProperty(Property.DTSTART)

        when:
        def result = dtStart.validate()

        then:
        result.hasErrors()
        result.entries*.message == ['Unresolvable TZID [Unknown/Zone]']

        when:
        new VEventUserAgent(new ProdId('-//x//y//EN'), new Organizer('mailto:organizer@example.com'),
                { new Uid('x') }).reply(calendar)

        then:
        def e = thrown(RuntimeException)
        e.message.startsWith('One or more components has errors')
    }

    def 'validation reports a value that is not a date-time for its TZID'() {
        given:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)
        DtStart<?> dtStart = event('DTSTART;TZID=Europe/Paris:garbage').getRequiredProperty(Property.DTSTART)

        expect:
        dtStart.validate().entries*.message == ['Invalid DTSTART value [garbage]']
    }

    // dateproperty-value-date-time-parameter-date-value-yields-localdate
    def 'a value that does not match its VALUE parameter is rejected when parsed strictly'() {
        when:
        parse(prop)

        then:
        thrown(ParserException)

        where:
        prop << ['DTSTART;VALUE=DATE-TIME:20120318', 'RECURRENCE-ID;VALUE=DATE-TIME:20120318',
                 'DUE;VALUE=DATE-TIME:20120318']
    }

    def 'a value that matches its VALUE parameter, or has none, still parses'() {
        expect:
        event(prop).getRequiredProperty(Property.DTSTART).value == value

        where:
        prop                                     | value
        'DTSTART;VALUE=DATE:20120318'            | '20120318'
        'DTSTART;VALUE=DATE-TIME:20120318T100000' | '20120318T100000'
        'DTSTART:20120318'                       | '20120318'
    }

    def 'validation reports a value that does not match its VALUE parameter'() {
        given:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)
        DtStart<?> dtStart = event('DTSTART;VALUE=DATE-TIME:20120318').getRequiredProperty(Property.DTSTART)

        expect:
        dtStart.validate().entries*.message == ['DTSTART value [20120318] does not match VALUE=DATE-TIME']
    }

    // addresslist-splits-on-comma-inside-quoted-uri
    def 'a quoted cal-address containing a comma is one address'() {
        given:
        def attendee = event("ATTENDEE;${param}=${value}:mailto:c@example.com").getRequiredProperty(Property.ATTENDEE)

        expect:
        attendee.getRequiredParameter(param).value == value
        (param == 'MEMBER' ? ((Member) attendee.getRequiredParameter(param)).groups
                : ((DelegatedTo) attendee.getRequiredParameter(param)).delegatees) == expected.collect { URI.create(it) }

        where:
        param          | value                                                     | expected
        'DELEGATED-TO' | '"mailto:a@example.com,b@example.com"'                    | ['mailto:a@example.com,b@example.com']
        'DELEGATED-TO' | '"mailto:a@example.com","mailto:b@example.com"'           | ['mailto:a@example.com', 'mailto:b@example.com']
        'MEMBER'       | '"mailto:list@example.com,other@example.com"'             | ['mailto:list@example.com,other@example.com']
        'DELEGATED-TO' | '"mailto:a@example.com"'                                  | ['mailto:a@example.com']
    }

    def 'a cal-address containing a comma round-trips'() {
        given:
        def location = new Location('')
        location.add(new DelegatedTo([new URI('mailto', ',', null)]))
        def calendar = parse(location.toString())

        expect:
        calendar.getComponent(Component.VEVENT).get().getRequiredProperty(Property.LOCATION)
                .getRequiredParameter(Parameter.DELEGATED_TO).value == '"mailto:,"'
    }

    def 'a quoted parameter that is not an address list still loses its quotes'() {
        expect:
        event('ATTENDEE;CN="Doe, John":mailto:c@example.com').getRequiredProperty(Property.ATTENDEE)
                .getRequiredParameter(Parameter.CN).value == 'Doe, John'
    }
}
