package net.fortuna.ical4j.data

import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.model.component.VAlarm
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.Uid
import net.fortuna.ical4j.util.CompatibilityHints
import net.fortuna.ical4j.validate.ValidationException
import spock.lang.Specification

import java.time.Duration
import java.time.Instant

/**
 * A validating {@link CalendarOutputter} rejects a calendar that validation reports errors for (#668).
 */
class CalendarOutputterValidationSpec extends Specification {

    def cleanup() {
        CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION)
    }

    /** A calendar with PRODID and VERSION, holding the given event. */
    static Calendar calendarWith(VEvent event) {
        Calendar calendar = new Calendar().withProdId('-//ical4j//test//EN').withDefaults().getFluentTarget()
        calendar.add(event)
        calendar
    }

    static VEvent event(boolean withUid) {
        def event = new VEvent(Instant.parse('2026-07-01T09:00:00Z'), Duration.ofMinutes(30), 'Title')
        if (withUid) {
            event.add(new Uid('outputter-validation-1'))
        }
        event
    }

    /** Adds an alarm with a TRIGGER but no ACTION. */
    static VEvent withAlarm(VEvent event) {
        event.add(new VAlarm(Duration.ofHours(-1)))
        event
    }

    def 'a validating outputter throws for a calendar with errors and writes nothing: #description'() {
        given:
        def calendar = calendarWith(event)
        def out = new StringWriter()

        when:
        outputter.output(calendar, out)

        then:
        def e = thrown(ValidationException)
        expectedErrors.every { e.message.contains(it) }

        and:
        out.toString().isEmpty()

        where:
        description                 | outputter                   | event                       | expectedErrors
        'event without UID'         | new CalendarOutputter()     | event(false)                | ['VEVENT', 'UID']
        'alarm without ACTION'      | new CalendarOutputter(true) | withAlarm(event(true))      | ['VALARM', 'ACTION']
        'both, as reported in #668' | new CalendarOutputter(true) | withAlarm(event(false))     | ['VEVENT', 'UID', 'VALARM', 'ACTION']
    }

    def 'a validating outputter writes a valid calendar'() {
        given:
        def out = new StringWriter()

        when:
        new CalendarOutputter().output(calendarWith(event(true)), out)

        then:
        out.toString().startsWith('BEGIN:VCALENDAR')
        out.toString().contains('UID:outputter-validation-1')
    }

    def 'a non-validating outputter writes a calendar with errors'() {
        given:
        def out = new StringWriter()

        when:
        new CalendarOutputter(false).output(calendarWith(withAlarm(event(false))), out)

        then:
        out.toString().contains('BEGIN:VALARM')
    }

    def 'relaxed validation reports a missing UID as a warning, which does not stop output'() {
        given:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION, true)
        def out = new StringWriter()

        when:
        new CalendarOutputter().output(calendarWith(event(false)), out)

        then:
        out.toString().contains('BEGIN:VEVENT')
    }

    def 'relaxed validation still rejects an alarm without ACTION'() {
        given:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION, true)

        when:
        new CalendarOutputter().output(calendarWith(withAlarm(event(true))), new StringWriter())

        then:
        def e = thrown(ValidationException)
        e.message.contains('ACTION')
    }
}
