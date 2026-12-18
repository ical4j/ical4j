package net.fortuna.ical4j.model

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.component.VEvent
import groovy.transform.CompileStatic
import spock.lang.Specification
import spock.lang.Timeout

import java.time.*
import java.time.temporal.Temporal

/**
 * Exception dates are subtracted from a recurrence set by lookup rather than by comparing every occurrence with
 * every exception date (GHSA-64gr-c3f3-rcfr).
 */
class RecurrenceSetExceptionSpec extends Specification {

    def 'exception dates match occurrence starts exactly as TemporalComparator does'() {
        given: 'occurrence starts and exception dates of every temporal type, around a clock change in the default zone'
        ZoneId zone = TimeZone.getDefault().toZoneId()
        def transition = zone.rules.nextTransition(Instant.parse('2024-01-01T00:00:00Z'))
        Instant base = transition ? transition.instant : Instant.parse('2024-06-01T00:00:00Z')
        def temporals = []
        (-3..3).each { h ->
            [0, 30].each { m ->
                Instant i = base.plus(Duration.ofHours(h).plusMinutes(m))
                LocalDateTime local = LocalDateTime.ofInstant(i, ZoneOffset.UTC)
                temporals << i
                temporals << i.atOffset(ZoneOffset.UTC)
                temporals << i.atOffset(ZoneOffset.ofHours(2))
                temporals << i.atZone(ZoneId.of('Europe/Berlin'))
                temporals << i.atZone(zone)
                temporals << LocalDateTime.ofInstant(i, zone)
                temporals << local
                temporals << local.toLocalDate()
            }
        }

        expect: 'each occurrence is removed exactly when some exception date compares equal to it'
        def rnd = new Random(7)
        200.times {
            def exceptions = temporals.findAll { rnd.nextInt(4) == 0 }
            temporals.each { Temporal start ->
                def expected = exceptions.any { equal(start, it as Temporal) }
                def set = new RecurrenceSet.Builder<Temporal>().start(start).recurrenceDates([])
                        .exceptionDates(exceptions).period(new Period<>(start, start)).build()
                assert set.isEmpty() == expected : "start=$start exceptions=$exceptions"
            }
        }
    }

    /** compares as Java callers do, through compare(Temporal, Temporal), not Groovy's choice of overload */
    @CompileStatic
    static boolean equal(Temporal a, Temporal b) {
        TemporalComparator.INSTANCE.compare(a, b) == 0
    }

    @Timeout(20)
    def 'many exception dates do not multiply the cost of a large recurrence set'() {
        given: 'a day of secondly occurrences and 20,000 exception dates, of which the first ten match'
        def exdates = (0..<10).collect { String.format('20261203T0000%02dZ', it) } +
                (0..<20_000).collect { String.format('2030%02d%02dT%02d%02d00Z', 1 + it.intdiv(28 * 24 * 60) % 12,
                        1 + it.intdiv(24 * 60) % 28, it.intdiv(60) % 24, it % 60) }
        VEvent event = new CalendarBuilder().build(new StringReader("""BEGIN:VCALENDAR\r
VERSION:2.0\r
PRODID:-//ical4j//test//EN\r
BEGIN:VEVENT\r
UID:many-exdates\r
DTSTAMP:20261203T000000Z\r
DTSTART:20261203T000000Z\r
RRULE:FREQ=SECONDLY;UNTIL=20261203T235959Z\r
EXDATE:${exdates.join(',')}\r
END:VEVENT\r
END:VCALENDAR\r
""")).getComponent('VEVENT').get() as VEvent

        when:
        def occurrences = event.calculateRecurrenceSet(
                new Period<>(Instant.parse('2026-12-03T00:00:00Z'), Instant.parse('2026-12-04T00:00:00Z')))

        then: 'the matching exception dates are removed'
        occurrences.size() == 86_400 - 10
        Instant.from(occurrences.first().start) == Instant.parse('2026-12-03T00:00:10Z')
    }
}
