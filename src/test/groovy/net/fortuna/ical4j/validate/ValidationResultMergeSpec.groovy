package net.fortuna.ical4j.validate

import net.fortuna.ical4j.data.CalendarBuilder
import spock.lang.Specification
import spock.lang.Timeout

/**
 * Validation results of many properties and components are accumulated in linear time (GHSA-v4cq-x686-r8x9).
 */
class ValidationResultMergeSpec extends Specification {

    static String calendar(int properties) {
        def dtends = (0..<properties).collect { "DTEND;TZID=a${it}:20270101T000000\r\n" }.join()
        "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//test//EN\r\nBEGIN:VEVENT\r\nUID:x\r\nDTSTAMP:20270101T000000Z\r\n" +
                "DTSTART:20270101T000000Z\r\n${dtends}END:VEVENT\r\nBEGIN:VEVENT\r\nUID:y\r\n" +
                "DTSTAMP:20270101T000000Z\r\nDTSTART;TZID=b:20270101T000000\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
    }

    @Timeout(20)
    def 'a component with many properties that each report a distinct entry validates in linear time'() {
        given: 'an event with 20,000 DTEND properties, each with a distinct unresolvable TZID'
        def calendar = new CalendarBuilder().build(new StringReader(calendar(20_000)))

        when:
        def result = calendar.validate(true)

        then: 'every entry is reported, from both events'
        result.entries.count { it.message.startsWith('Unresolvable TZID [a') } == 20_000
        result.entries.any { it.message == 'Unresolvable TZID [b]' }
    }

    def 'merge leaves both results unchanged'() {
        given:
        def a = new ValidationResult(new ValidationEntry('a', ValidationEntry.Severity.ERROR, 'X'))
        def b = new ValidationResult(new ValidationEntry('b', ValidationEntry.Severity.WARNING, 'X'))

        when:
        def merged = a.merge(b)

        then:
        merged.entries.size() == 2
        a.entries.size() == 1
        b.entries.size() == 1
        a.merge(ValidationResult.EMPTY).is(a)
    }
}
