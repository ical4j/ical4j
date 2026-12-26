package net.fortuna.ical4j.model

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.component.VEvent
import spock.lang.Specification

import java.time.Duration
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.temporal.Temporal
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory
import java.util.concurrent.TimeUnit

/**
 * Zone rules built from a VTIMEZONE can return the same transition from {@code nextTransition} again. Calculating a
 * recurrence set must still finish (GHSA-fphm-m8hv-mwrh).
 */
class RecurrenceSetZoneTransitionSpec extends Specification {

    /** Two onsets at the same instant on 1 October 2020-2023. */
    static final String TWO_ONSETS = '''BEGIN:VCALENDAR\r
VERSION:2.0\r
PRODID:-//example//EN\r
BEGIN:VTIMEZONE\r
TZID:/example/two-onsets\r
BEGIN:DAYLIGHT\r
DTSTART:20000401T020000\r
TZOFFSETFROM:+0200\r
TZOFFSETTO:+0300\r
RRULE:FREQ=YEARLY;BYMONTH=4;BYMONTHDAY=1\r
END:DAYLIGHT\r
BEGIN:STANDARD\r
DTSTART:20001001T030000\r
TZOFFSETFROM:+0300\r
TZOFFSETTO:+0200\r
RRULE:FREQ=YEARLY;BYMONTH=10;BYMONTHDAY=1\r
END:STANDARD\r
BEGIN:DAYLIGHT\r
DTSTART:20201001T020000\r
TZOFFSETFROM:+0200\r
TZOFFSETTO:+0300\r
RRULE:FREQ=YEARLY;BYMONTH=10;BYMONTHDAY=1;UNTIL=20240101T000000Z\r
END:DAYLIGHT\r
END:VTIMEZONE\r
BEGIN:VEVENT\r
UID:1\r
DTSTAMP:20230101T000000Z\r
DTSTART;TZID=/example/two-onsets:20200101T120000\r
DURATION:P1D\r
RRULE:FREQ=DAILY\r
END:VEVENT\r
END:VCALENDAR\r
'''

    /**
     * A yearly change at midnight on 1 January. Whether the rules repeat it depends on the date they are built
     * (reported to loop with the clock in late January 2027), so this case cannot be pinned to the failing state.
     */
    static final String NEW_YEAR = '''BEGIN:VCALENDAR\r
VERSION:2.0\r
PRODID:-//example//EN\r
BEGIN:VTIMEZONE\r
TZID:/example/new-year\r
BEGIN:STANDARD\r
DTSTART:20200101T000000\r
TZOFFSETFROM:+0100\r
TZOFFSETTO:+0000\r
RRULE:FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=1\r
END:STANDARD\r
BEGIN:DAYLIGHT\r
DTSTART:20201004T000000\r
TZOFFSETFROM:+0000\r
TZOFFSETTO:+0100\r
RRULE:FREQ=YEARLY;BYMONTH=10;BYDAY=1SU\r
END:DAYLIGHT\r
END:VTIMEZONE\r
BEGIN:VEVENT\r
UID:1\r
DTSTAMP:20230101T000000Z\r
DTSTART;TZID=/example/new-year:20301231T120000\r
DURATION:P1D\r
RRULE:FREQ=DAILY;COUNT=3\r
END:VEVENT\r
END:VCALENDAR\r
'''

    def 'a recurrence set finishes when zone rules repeat a transition: #description'() {
        given:
        def calendar = new CalendarBuilder().build(new StringReader(ics))
        VEvent event = calendar.getComponent(Component.VEVENT).get()

        and: 'a daemon thread, as a busy loop ignores the interrupt that spock.lang.Timeout sends'
        def executor = Executors.newSingleThreadExecutor({ Runnable r ->
            def thread = new Thread(r)
            thread.daemon = true
            thread
        } as ThreadFactory)

        when:
        def starts = executor.submit({
            event.calculateRecurrenceSet(new Period<>(OffsetDateTime.parse(start), Duration.ofDays(7)))
                    .collect { LocalDateTime.from(it.start as Temporal) }
        } as Callable<List<LocalDateTime>>).get(30, TimeUnit.SECONDS)

        then:
        starts.containsAll(expected.collect { LocalDateTime.parse(it) })

        cleanup:
        executor.shutdownNow()

        where:
        description             | ics        | start                  | expected
        'two onsets at once'    | TWO_ONSETS | '2020-10-01T00:00:00Z' | ['2020-10-01T12:00', '2020-10-02T12:00', '2020-10-07T12:00']
        'midnight on 1 January' | NEW_YEAR   | '2031-01-01T00:00:00Z' | ['2031-01-01T12:00', '2031-01-02T12:00']
    }
}
