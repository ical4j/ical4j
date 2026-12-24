package net.fortuna.ical4j.model

import net.fortuna.ical4j.transform.recurrence.Frequency
import spock.lang.Specification
import spock.lang.Timeout

import java.time.*

/**
 * Rules calculated in the Hijri and Coptic calendars (RFC 7529).
 */
class RecurRScaleSpec extends Specification {

    static final ZoneId CAIRO = ZoneId.of('Africa/Cairo')

    /**
     * The rules in rscale-occurrences.txt, with their expected dates.
     */
    static List<List> occurrences() {
        RecurRScaleSpec.getResourceAsStream('rscale-occurrences.txt').readLines('UTF-8')
                .findAll { it && !it.startsWith('#') }
                .collect { line ->
                    def (rule, start, end, dates) = line.split(/\|/)
                    [rule, LocalDate.parse(start), LocalDate.parse(end),
                     dates.split(',').collect { LocalDate.parse(it) }]
                }
    }

    static List<LocalDate> dates(String rule, String start, String end) {
        new Recur<LocalDate>(rule).getDates(LocalDate.parse(start), LocalDate.parse(start), LocalDate.parse(end))
    }

    def 'dates of #rule from #start'() {
        expect:
        new Recur<LocalDate>(rule).getDates(start, start, end) == expected

        where:
        [rule, start, end, expected] << occurrences()
    }

    def 'zoned and offset date-times of #rule from #start'() {
        given: 'a seed late in the day, which is another date in UTC'
        def zoned = start.atTime(23, 30).atZone(CAIRO)
        def offset = start.atTime(23, 30).atOffset(ZoneOffset.ofHours(-5))

        expect:
        new Recur<ZonedDateTime>(rule).getDates(zoned, zoned, end.atTime(23, 30).atZone(CAIRO)) ==
                expected.collect { it.atTime(23, 30).atZone(CAIRO) }
        new Recur<OffsetDateTime>(rule).getDates(offset, offset, end.atTime(23, 30).atOffset(offset.offset)) ==
                expected.collect { it.atTime(23, 30).atOffset(offset.offset) }

        where:
        [rule, start, end, expected] << occurrences()
    }

    def 'getNextDate agrees with getDates for #rule from #start'() {
        given:
        def recur = new Recur<LocalDate>(rule)

        expect:
        def previous = start.minusDays(1)
        expected.each {
            assert recur.getNextDate(start, previous) == it
            previous = it
        }

        where:
        [rule, start, end, expected] << occurrences()
    }

    def 'a period that starts at each occurrence of #rule includes the occurrence'() {
        given:
        def recur = new Recur<LocalDate>(rule)

        expect:
        expected.eachWithIndex { date, i ->
            assert recur.getDates(start, date, end) == expected.drop(i)
        }

        where:
        [rule, start, end, expected] << occurrences()
    }

    def 'UNTIL is inclusive and COUNT counts from the seed'() {
        expect:
        dates('RSCALE=ISLAMIC;FREQ=YEARLY;UNTIL=20260616', '2024-07-07', '2034-12-31')*.toString() ==
                ['2024-07-07', '2025-06-26', '2026-06-16']
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=YEARLY;COUNT=3').getDates(LocalDate.of(2024, 7, 7),
                LocalDate.of(2026, 1, 1), LocalDate.of(2034, 12, 31)) == [LocalDate.of(2026, 6, 16)]
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=YEARLY;COUNT=3').getNextDate(LocalDate.of(2024, 7, 7),
                LocalDate.of(2026, 6, 16)) == null
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=YEARLY;UNTIL=20260616').getNextDate(LocalDate.of(2024, 7, 7),
                LocalDate.of(2026, 6, 16)) == null
    }

    def 'the maximum number of dates applies'() {
        given:
        def seed = LocalDate.of(2024, 7, 7)

        expect:
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=MONTHLY').getDates(seed, seed, seed.plusYears(5), max).size() == size

        where:
        max | size
        0   | 0
        2   | 2
    }

    def 'an occurrence that SKIP moves to the day of another is returned and counted once'() {
        expect: 'day 30 of Safar, which has 29 days, is moved to the first of the next month'
        dates('RSCALE=ISLAMIC-CIVIL;FREQ=MONTHLY;SKIP=FORWARD;BYMONTHDAY=1,30;COUNT=4', '2024-08-07', '2025-12-31')
                *.toString() == ['2024-08-07', '2024-09-05', '2024-10-04', '2024-10-05']
    }

    def 'occurrences are in order when SKIP moves a later time to the first day of the next month'() {
        given: 'the last time of day 30, and the first time of the 1st'
        def recur = new Recur<LocalDateTime>(
                'RSCALE=ISLAMIC;FREQ=MONTHLY;SKIP=FORWARD;BYMONTHDAY=1,30;BYHOUR=9,17;BYSETPOS=1,-1')
        def seed = LocalDateTime.of(2025, 1, 1, 9, 0)

        when:
        def found = recur.getDates(seed, seed, seed.plusYears(2))
        def next = []
        def date = seed.minusSeconds(1)
        while ((date = recur.getNextDate(seed, date)) != null && date <= seed.plusYears(2)) {
            next << date
        }

        then:
        next == found
        found == found.toSet().sort()
    }

    def '#rscale is parsed, written and rebuilt'() {
        given:
        def text = "RSCALE=$rscale;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=30;SKIP=FORWARD"
        def recur = new Recur<LocalDate>(text.toString())

        expect:
        recur.toString() == text
        recur == new Recur<LocalDate>(text.toLowerCase(Locale.ROOT))
        recur == new Recur.Builder<LocalDate>(recur).build()
        recur == new Recur.Builder<LocalDate>().rscale(value).frequency(Frequency.YEARLY)
                .monthList(Month.valueOf(9)).monthDayList(30).skip(Recur.Skip.FORWARD).build()

        where:
        rscale             | value
        'ISLAMIC'          | Recur.RScale.ISLAMIC
        'ISLAMIC-UMALQURA' | Recur.RScale.ISLAMIC_UMALQURA
        'ISLAMIC-CIVIL'    | Recur.RScale.ISLAMIC_CIVIL
        'ISLAMIC-TBLA'     | Recur.RScale.ISLAMIC_TBLA
        'COPTIC'           | Recur.RScale.COPTIC
    }

    def 'an RSCALE value with an underscore or an unknown one is rejected'() {
        when:
        new Recur<LocalDate>("RSCALE=$rscale;FREQ=YEARLY".toString())

        then:
        def e = thrown(IllegalArgumentException)
        e.message == "Invalid value $rscale for RSCALE"

        where:
        rscale << ['ISLAMIC_CIVIL', 'ISLAMIC-RGSA', 'KLINGON']
    }

    def 'RSCALE applies to the parts before it'() {
        expect:
        new Recur<LocalDate>('FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1;RSCALE=COPTIC') ==
                new Recur<LocalDate>('RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1')

        when: 'the Hijri calendar does not have the month'
        new Recur<LocalDate>('FREQ=YEARLY;BYMONTH=13;RSCALE=ISLAMIC')

        then:
        thrown(IllegalArgumentException)
    }

    def 'Umm al-Qura is followed by the civil calendar without a gap'() {
        expect: 'each month starts the day after the last day of the previous month'
        def rule = 'RSCALE=ISLAMIC-UMALQURA;FREQ=MONTHLY;BYMONTHDAY='
        def firsts = dates(rule + '1', start, end)
        def lasts = dates(rule + '-1', start, end)
        firsts.size() > 48
        firsts.drop(1).every { lasts.contains(it.minusDays(1)) }

        and: 'the civil calendar is used outside the years of Umm al-Qura'
        dates('RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1', civilStart, civilEnd) ==
                dates('RSCALE=ISLAMIC-CIVIL;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1', civilStart, civilEnd)

        where:
        start        | end          | civilStart   | civilEnd
        '1880-01-01' | '1885-12-31' | '1850-01-01' | '1880-12-31'
        '2172-01-01' | '2177-12-31' | '2176-01-01' | '2220-12-31'
    }

    @Timeout(20)
    def 'a sparse rule is searched past the months it excludes: #rule'() {
        given:
        def recur = new Recur<LocalDateTime>(rule)
        def seed = LocalDateTime.of(2025, 1, 1, 9, 0)

        expect:
        recur.getNextDate(seed, seed) == LocalDateTime.parse(first)
        recur.getDates(seed, seed, seed.plusYears(1))[0] == LocalDateTime.parse(first)

        where: 'month 13 of 1741 is from 6 to 10 September 2025, and Ramadan 1446 from 1 March 2025'
        rule                                                          | first
        'RSCALE=COPTIC;FREQ=DAILY;BYMONTH=13'                         | '2025-09-06T09:00'
        'RSCALE=COPTIC;FREQ=WEEKLY;BYMONTH=13;BYDAY=TU'               | '2025-09-09T09:00'
        'RSCALE=COPTIC;FREQ=HOURLY;BYMONTH=13'                        | '2025-09-06T00:00'
        'RSCALE=COPTIC;FREQ=HOURLY;INTERVAL=5;BYMONTH=13'             | '2025-09-06T02:00'
        'RSCALE=COPTIC;FREQ=SECONDLY;BYMONTH=13;BYHOUR=9'             | '2025-09-06T09:00'
        'RSCALE=ISLAMIC;FREQ=MINUTELY;BYMONTH=9;BYMONTHDAY=2'         | '2025-03-02T00:00'
        'RSCALE=ISLAMIC;FREQ=MINUTELY;BYMONTH=9;BYDAY=FR;BYHOUR=18'   | '2025-03-07T18:00'
    }

    def 'a sparse rule keeps the phase of INTERVAL'() {
        given:
        def seed = LocalDate.of(2025, 1, 1)
        def end = LocalDate.of(2060, 12, 31)
        def month13 = dates('RSCALE=COPTIC;FREQ=DAILY;BYMONTH=13', '2025-01-01', '2060-12-31')

        expect:
        dates('RSCALE=COPTIC;FREQ=DAILY;INTERVAL=4;BYMONTH=13', '2025-01-01', '2060-12-31') ==
                month13.findAll { (it.toEpochDay() - seed.toEpochDay()) % 4 == 0 }
        month13.last() <= end
    }

    @Timeout(20)
    def 'a rule without occurrences ends'() {
        given:
        def seed = LocalDate.of(2025, 1, 1)

        expect:
        new Recur<LocalDate>(rule).getNextDate(seed, seed) == null

        where:
        rule << ['RSCALE=COPTIC;FREQ=DAILY;BYMONTH=13;BYMONTHDAY=7', 'RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=7',
                 'RSCALE=COPTIC;FREQ=WEEKLY;BYMONTH=5L']
    }

    def 'SKIP moves a leap month, which these calendars do not have, to the month before or after it'() {
        expect:
        dates("RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=$leapMonth;BYMONTHDAY=1;SKIP=$skip", '2025-01-01', '2030-12-31') ==
                (month ? dates("RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=$month;BYMONTHDAY=1", '2025-01-01', '2030-12-31') : [])

        where:
        leapMonth | skip       | month
        '5L'      | 'OMIT'     | null
        '5L'      | 'BACKWARD' | 5
        '5L'      | 'FORWARD'  | 6
        '12L'     | 'FORWARD'  | 1
    }

    def 'BYMONTHDAY and BYYEARDAY limit sub-daily rules in the calendar of the rule'() {
        given:
        def seed = LocalDateTime.of(2025, 1, 1, 0, 0)

        expect:
        new Recur<LocalDateTime>("RSCALE=ISLAMIC;FREQ=HOURLY;INTERVAL=12;$part".toString())
                .getDates(seed, seed, seed.plusYears(2).minusSeconds(1)) ==
                dates("RSCALE=ISLAMIC;FREQ=YEARLY;$part", '2025-01-01', '2026-12-31')
                        .collectMany { [it.atStartOfDay(), it.atTime(12, 0)] }

        where:
        part << ['BYMONTHDAY=1,-1', 'BYYEARDAY=1,-1,200', 'BYMONTH=9;BYMONTHDAY=27']
    }

    def 'a UTC instant is supported without parts that limit the days, as for Gregorian rules'() {
        given:
        def seed = Instant.parse('2025-01-01T09:00:00Z')

        expect:
        new Recur<Instant>("${rscale}FREQ=DAILY;INTERVAL=2;COUNT=2".toString())
                .getDates(seed, seed, seed + Duration.ofDays(9)) == [seed, seed + Duration.ofDays(2)]

        when:
        new Recur<Instant>("${rscale}FREQ=DAILY;BYMONTHDAY=1".toString()).getDates(seed, seed, seed + Duration.ofDays(9))

        then:
        thrown(IllegalArgumentException)

        where:
        rscale << ['', 'RSCALE=ISLAMIC;']
    }

    def 'BYHOUR expands each date and BYSETPOS selects from them'() {
        given:
        def seed = LocalDate.of(2025, 3, 1).atTime(4, 0).atZone(CAIRO)

        expect:
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1,2;BYHOUR=4,18;BYSETPOS=1,-1;COUNT=3')
                .getDates(seed, seed, seed.plusYears(3))*.toLocalDateTime()*.toString() ==
                ['2025-03-01T04:00', '2025-03-02T18:00', '2026-02-18T04:00']
    }
}
