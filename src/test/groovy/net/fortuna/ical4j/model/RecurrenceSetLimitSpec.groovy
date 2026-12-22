package net.fortuna.ical4j.model

import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.DtStart
import net.fortuna.ical4j.model.property.RRule
import spock.lang.Specification
import spock.lang.Timeout

import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * The limit on the dates {@link RecurrenceSet.Builder} generates from recurrence and exception rules
 * (GHSA-948p-w3h8-6prc).
 */
class RecurrenceSetLimitSpec extends Specification {

    static final ZonedDateTime START = ZonedDateTime.of(2024, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)

    static RecurrenceSet.Builder<ZonedDateTime> daily() {
        new RecurrenceSet.Builder<ZonedDateTime>().start(START)
                .recurrenceRules([new Recur<ZonedDateTime>('FREQ=DAILY')])
                // the limit counts the dates generated, which include one at the period end
                .period(new Period<>(START, START.plusDays(10).minusHours(1)))
    }

    def 'a recurrence set within the limit is returned in full'() {
        expect:
        daily().maxPeriods(10).build().size() == 10
    }

    def 'rules generating more dates than the limit throw rather than return an incomplete set'() {
        when:
        daily().maxPeriods(9).build()

        then:
        def e = thrown(IllegalArgumentException)
        e.message.contains(RecurrenceSupport.KEY_MAX_PERIODS)
    }

    def 'the limit applies to all the recurrence rules of a set together'() {
        when:
        daily().recurrenceRules([new Recur<ZonedDateTime>('FREQ=DAILY'),
                                 new Recur<ZonedDateTime>('FREQ=DAILY;BYHOUR=12')])
                .maxPeriods(15).build()

        then:
        thrown(IllegalArgumentException)
    }

    def 'the limit applies to exception rules'() {
        when:
        new RecurrenceSet.Builder<ZonedDateTime>().start(START)
                .exceptionRules([new Recur<ZonedDateTime>('FREQ=HOURLY')])
                .period(new Period<>(START, START.plusDays(10)))
                .maxPeriods(100).build()

        then:
        thrown(IllegalArgumentException)
    }

    def 'a limit less than 1 removes the limit'() {
        expect:
        daily().maxPeriods(0).build().size() == 10
    }

    @Timeout(10)
    def 'a long DURATION does not make a point query materialise every occurrence since DTSTART'() {
        given: 'a secondly event a week old whose occurrences each last 100 years'
        def now = ZonedDateTime.now(ZoneOffset.UTC).withNano(0)
        VEvent event = new VEvent()
        event.add(new DtStart<>(now.minusDays(7)))
        event.add(new net.fortuna.ical4j.model.property.Duration(java.time.Period.ofDays(36500)))
        event.add(new RRule<>('FREQ=SECONDLY'))

        when: 'a point query is made, which every one of its 604,801 occurrences overlaps'
        event.calculateRecurrenceSet(new Period<>(now, now))

        then: 'generation stops at the default limit'
        def e = thrown(IllegalArgumentException)
        e.message.contains(String.valueOf(RecurrenceSupport.DEFAULT_MAX_PERIODS))
    }
}
