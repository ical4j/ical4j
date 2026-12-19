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
import net.fortuna.ical4j.data.CalendarOutputter
import net.fortuna.ical4j.data.DefaultPropertyFactorySupplier
import net.fortuna.ical4j.data.ParserException
import net.fortuna.ical4j.model.*
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.parameter.XParameter
import net.fortuna.ical4j.model.property.*
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Specification

/**
 * Regression tests for the eighth batch of findings from the contributed fuzz harnesses (parser leniency).
 */
class FuzzFindingsBatch8Spec extends Specification {

    static String ics(String props) {
        ['BEGIN:VCALENDAR', 'PRODID:-//x//y//EN', 'VERSION:2.0', 'BEGIN:VEVENT', 'UID:1',
         'DTSTAMP:20250101T000000Z', *props.split('\n'), 'END:VEVENT', 'END:VCALENDAR'].join('\r\n') + '\r\n'
    }

    static Calendar parse(String ics) {
        new CalendarBuilder().build(new StringReader(ics))
    }

    static Calendar parseRelaxed(String ics) {
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)
        new CalendarBuilder().build(new StringReader(ics))
    }

    static VEvent event(Calendar calendar) {
        calendar.<VEvent>getComponent(Component.VEVENT).orElseThrow()
    }

    static Calendar roundTrip(Calendar calendar) {
        def out = new StringWriter()
        new CalendarOutputter(false).output(calendar, out)
        parse(out.toString())
    }

    static Calendar roundTripRelaxed(Calendar calendar) {
        def out = new StringWriter()
        new CalendarOutputter(false).output(calendar, out)
        parseRelaxed(out.toString())
    }

    def cleanup() {
        CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING)
    }

    // parser-accepts-line-without-colon-or-illegal-name-as-xproperty

    def 'a line without a colon is rejected under strict parsing'() {
        when:
        parse(ics(lines))

        then:
        thrown(ParserException)

        where:
        lines << [
                'DESCRIPTION:first part\nsecond part\nSUMMARY:Meeting',
                'DESCRIPTION:first part\nsecond\nSUMMARY:Meeting',
        ]
    }

    def 'a line without a colon is skipped under relaxed parsing, keeping the next property'() {
        when:
        def calendar = parseRelaxed(ics(lines))
        def props = event(calendar).getProperties()

        then:
        props*.name == ['UID', 'DTSTAMP', 'DESCRIPTION', 'SUMMARY']
        event(calendar).<Summary>getProperty(Property.SUMMARY).get().value == 'Meeting'

        and: 'the calendar written back re-parses the same'
        roundTripRelaxed(calendar) == calendar

        where:
        lines << [
                'DESCRIPTION:first part\nsecond part\nSUMMARY:Meeting',
                'DESCRIPTION:first part\nsecond\nSUMMARY:Meeting',
                'DESCRIPTION:first part\nsecond part\tx\nSUMMARY:Meeting',
        ]
    }

    def 'a property name that could not be written back is rejected under strict parsing'() {
        when:
        parse(ics("DESCRIPTION:first part\n${line}\nSUMMARY:Meeting"))

        then:
        thrown(ParserException)

        where:
        line << ['second part:value', 'X-A\u0001B:value']
    }

    def 'a property name that could not be written back is skipped under relaxed parsing'() {
        when:
        def calendar = parseRelaxed(ics("DESCRIPTION:first part\n${line}\nSUMMARY:Meeting"))

        then:
        event(calendar).getProperties()*.name == ['UID', 'DTSTAMP', 'DESCRIPTION', 'SUMMARY']

        where:
        line << ['second part:value', 'X-A\u0001B:value']
    }

    def 'trailing whitespace after a property name is ignored'() {
        when:
        def calendar = parse(ics('SUMMARY :Meeting'))

        then:
        event(calendar).<Summary>getProperty(Property.SUMMARY).get().value == 'Meeting'
    }

    def 'an invitation with a bare LF fold does not lose the property after it'() {
        given: 'a DESCRIPTION continued on a line folded with a bare LF, which strict unfolding does not join'
        def ics = ['BEGIN:VCALENDAR', 'PRODID:-//x//y//EN', 'VERSION:2.0', 'BEGIN:VEVENT', 'UID:1',
                   'DTSTAMP:20250101T000000Z', 'DESCRIPTION:first part'].join('\r\n') + '\n second part\r\n' +
                ['SUMMARY:Meeting', 'END:VEVENT', 'END:VCALENDAR'].join('\r\n') + '\r\n'

        when:
        Calendar calendar
        try {
            calendar = parse(ics)
        } catch (ParserException ignored) {
            calendar = null
        }

        then: 'either the line is rejected or no property is swallowed'
        calendar == null || event(calendar).getProperty(Property.SUMMARY).isPresent()
        calendar == null || event(calendar).getProperties().every { it.name ==~ /[A-Za-z0-9-]+/ }
    }

    // parameter-value-leading-control-char-moves-into-property-value

    def 'a parameter value starting with an ordinary character keeps it'() {
        when:
        def calendar = parse(ics("SUMMARY;X-P=${paramValue}:Title"))
        def summary = event(calendar).<Summary>getProperty(Property.SUMMARY).get()

        then:
        summary.value == 'Title'
        summary.getParameter('X-P').get().value == paramValue

        where:
        paramValue << ['\u001cx', '\u001c', '=x', '\u001fa b']
    }

    def 'a parameter value with a leading control character round trips on a URI property'() {
        given:
        def calendar = parse(ics('ORGANIZER:mailto:a@example.com'))
        def organizer = event(calendar).<Organizer>getProperty(Property.ORGANIZER).get()
        organizer.add(new XParameter('X-TWAKE-PARAM', '\u001cx\n'))

        when:
        def reparsed = roundTrip(calendar)
        def result = event(reparsed).<Organizer>getProperty(Property.ORGANIZER).get()

        then:
        result.value == 'mailto:a@example.com'
        result.getParameter('X-TWAKE-PARAM').get().value == '\u001cx\n'
    }

    def 'an empty parameter value is still empty'() {
        when:
        def calendar = parse(ics('SUMMARY;X-P=;X-Q=1:Title'))
        def summary = event(calendar).<Summary>getProperty(Property.SUMMARY).get()

        then:
        summary.value == 'Title'
        summary.getParameter('X-P').get().value == ''
        summary.getParameter('X-Q').get().value == '1'
    }

    // propertybuilder-value-trims-leading-and-control-characters

    def 'leading whitespace of a TEXT value is kept'() {
        expect:
        new PropertyBuilder(new DefaultPropertyFactorySupplier().get()).name(name).value(value).build().value == expected

        where:
        name          | value             || expected
        'X-TEST'      | '  Weekly sync'   || '  Weekly sync'
        'SUMMARY'     | '  Weekly sync'   || '  Weekly sync'
        'DESCRIPTION' | '\tindented'      || '\tindented'
        'SUMMARY'     | 'Title  '         || 'Title'
        'SUMMARY'     | 'A\u0005'         || 'A'
    }

    def 'leading whitespace of other values is still removed'() {
        expect:
        new PropertyBuilder(new DefaultPropertyFactorySupplier().get()).name(name).value(value).build().value == expected

        where:
        name          | value                  || expected
        'DTSTART'     | ' 20250102T100000Z'    || '20250102T100000Z'
        'ORGANIZER'   | ' mailto:a@example.com' || 'mailto:a@example.com'
        'SEQUENCE'    | ' 2'                   || '2'
        'SUMMARY'     | ' x'                   || ' x'
    }

    def 'a SUMMARY with leading spaces round trips'() {
        given:
        def calendar = parse(ics('SUMMARY:Meeting'))
        event(calendar).replace(new Summary('  Weekly sync'))

        when:
        def reparsed = roundTrip(calendar)

        then:
        event(reparsed).<Summary>getProperty(Property.SUMMARY).get().value == '  Weekly sync'
    }
}
