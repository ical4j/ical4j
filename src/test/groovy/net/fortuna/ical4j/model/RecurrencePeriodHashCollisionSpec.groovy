package net.fortuna.ical4j.model

import groovy.transform.CompileStatic
import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.property.Uid
import spock.lang.Shared
import spock.lang.Specification
import spock.lang.Timeout

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * RDATE periods whose hash codes collide are collected in linear time (GHSA-mx55-r342-8cwp).
 */
class RecurrencePeriodHashCollisionSpec extends Specification {

    static final int COUNT = 30_000

    @Shared
    List<Period<LocalDateTime>> periods = collidingPeriods(COUNT)

    @Shared
    Calendar calendar = calendarOf(periods)

    /**
     * Floating periods that all share one hash code. Period hashes as Objects.hash(start, end, null), and a
     * floating date-time hashes as its date's hash, which is linear in the date for years before 2048, XOR
     * its time's hash, so for a start and an end time there is at most one end date giving a chosen hash.
     */
    @CompileStatic
    static List<Period<LocalDateTime>> collidingPeriods(int count) {
        int inverse31 = BigInteger.valueOf(31).modInverse(BigInteger.ONE.shiftLeft(32)).intValue()
        int target = Objects.hash(LocalDateTime.of(1000, 6, 15, 0, 0), LocalDateTime.of(1990, 6, 15, 0, 0), null)
        // end times whose hash leaves the end date's hash within the range of dates before 2048..
        List<LocalTime> endTimes = (0..<86400).collect { LocalTime.ofSecondOfDay(it as long) }
                .findAll { LocalTime t -> t.hashCode() >= 0 && t.hashCode() < (1 << 22) }
        List<Period<LocalDateTime>> result = []
        for (LocalDateTime start = LocalDate.of(1, 1, 1).atStartOfDay();
             start.year < 2048 && result.size() < count; start = start.plusDays(1)) {
            int endHash = (target - 29791 - 961 * start.hashCode()) * inverse31
            for (LocalTime endTime : endTimes) {
                int dateHash = endHash ^ endTime.hashCode()
                int year = dateHash >> 11, month = (dateHash >> 6) & 31, day = dateHash & 63
                if (dateHash < 0 || year < 1 || year >= 2048 || month < 1 || month > 12 || day < 1
                        || day > LocalDate.of(year, month, 1).lengthOfMonth()) {
                    continue
                }
                LocalDateTime end = LocalDate.of(year, month, day).atTime(endTime)
                if (end.isAfter(start) && Objects.hash(start, end, null) == target && result.size() < count) {
                    result << new Period<LocalDateTime>(start, end)
                }
            }
        }
        result
    }

    static Calendar calendarOf(List<Period<LocalDateTime>> periods) {
        def format = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
        def rdates = periods.collate(100).collect { group ->
            'RDATE;VALUE=PERIOD:' + group.collect { "${format.format(it.start)}/${format.format(it.end)}" }.join(',')
        }
        new CalendarBuilder().build(new StringReader(([
                'BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//ical4j//test//EN',
                'BEGIN:VEVENT', 'UID:collisions', 'DTSTAMP:20240101T000000Z',
                'DTSTART:00010101T000000', 'DTEND:00010101T010000'] + rdates + [
                'END:VEVENT', 'END:VCALENDAR']).join('\r\n') + '\r\n'))
    }

    def 'the generated periods are distinct and share one hash code'() {
        expect:
        periods.size() == COUNT
        new TreeSet<>(periods).size() == COUNT
        periods*.hashCode().unique().size() == 1
    }

    @Timeout(5)
    def 'colliding RDATE periods are collected in linear time'() {
        given:
        VEvent event = calendar.getComponent(Component.VEVENT).get()

        expect: 'every RDATE period, and the DTSTART period'
        event.calculateRecurrenceSet(new Period<>(LocalDateTime.of(1, 1, 1, 0, 0),
                LocalDateTime.of(2100, 1, 1, 0, 0))).size() == COUNT + 1
    }

    @Timeout(5)
    def 'colliding RDATE periods are collected in linear time by a component group'() {
        given:
        def group = new ComponentGroup<VEvent>(calendar.getComponents(Component.VEVENT), new Uid('collisions'))

        expect:
        group.calculateRecurrenceSet(new Period<>(LocalDateTime.of(1, 1, 1, 0, 0),
                LocalDateTime.of(2100, 1, 1, 0, 0))).size() == COUNT + 1
    }
}
