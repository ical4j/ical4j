package net.fortuna.ical4j.model

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.transform.recurrence.Frequency
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Specification
import spock.lang.Timeout

import java.time.*
import java.time.zone.ZoneOffsetTransitionRule
import java.time.zone.ZoneRules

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

    def 'the deprecated name ISLAMICC is read as ISLAMIC-CIVIL'() {
        given:
        def recur = new Recur<LocalDate>("FREQ=YEARLY;BYMONTH=9;RSCALE=$rscale".toString())

        expect:
        recur == new Recur<LocalDate>('RSCALE=ISLAMIC-CIVIL;FREQ=YEARLY;BYMONTH=9')
        recur.toString() == 'RSCALE=ISLAMIC-CIVIL;FREQ=YEARLY;BYMONTH=9'

        where:
        rscale << ['ISLAMICC', 'islamicc']
    }

    def 'COPTIC does not depend on the context class loader'() {
        given: 'a class loader without the classes of the application'
        def loader = Thread.currentThread().contextClassLoader
        Thread.currentThread().contextClassLoader = ClassLoader.platformClassLoader
        def seed = LocalDate.of(2025, 9, 6)
        def calendar = '''BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//ical4j//test//EN
BEGIN:VEVENT
UID:1
DTSTAMP:20250101T000000Z
DTSTART;VALUE=DATE:20250906
RRULE:RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1
END:VEVENT
END:VCALENDAR
'''.replace('\n', '\r\n')

        when: 'the rule is parsed with RSCALE first and last, built and read from a calendar'
        def rules = [new Recur<LocalDate>('RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1'),
                     new Recur<LocalDate>('FREQ=YEARLY;BYMONTH=13;BYMONTHDAY=1;RSCALE=COPTIC'),
                     new Recur.Builder<LocalDate>().rscale(Recur.RScale.COPTIC).frequency(Frequency.YEARLY)
                             .monthList(new Month(13, false)).monthDayList(1).build(),
                     new CalendarBuilder().build(new StringReader(calendar)).getComponents('VEVENT')[0]
                             .getRequiredProperty('RRULE').recur]

        then:
        rules.every { it.getDates(seed, seed, LocalDate.of(2026, 12, 31))*.toString() == ['2025-09-06', '2026-09-06'] }

        cleanup:
        Thread.currentThread().contextClassLoader = loader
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

    def 'an RSCALE that rules are not calculated in does not apply to the parts before it'() {
        when:
        new Recur<LocalDate>('FREQ=YEARLY;BYMONTH=13;RSCALE=ETHIOPIC')

        then:
        def e = thrown(IllegalArgumentException)
        e.message.startsWith('Value not in range [1 - 12]')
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
        'RSCALE=COPTIC;FREQ=SECONDLY;BYMONTH=13;BYHOUR=9;BYMINUTE=30' | '2025-09-06T09:30'
        'RSCALE=COPTIC;FREQ=SECONDLY;BYMINUTE=30'                     | '2025-01-01T09:30'
        'RSCALE=ISLAMIC;FREQ=MINUTELY;BYMONTH=9;BYMONTHDAY=2'         | '2025-03-02T00:00'
        'RSCALE=ISLAMIC;FREQ=MINUTELY;BYMONTH=9;BYDAY=FR;BYHOUR=18'   | '2025-03-07T18:00'
    }

    def 'a leap month that SKIP moves to the first month limits a weekly rule to it'() {
        expect:
        dates('RSCALE=ISLAMIC;FREQ=WEEKLY;BYMONTH=12L;SKIP=FORWARD;BYDAY=FR', '2025-06-27', '2025-08-01')*.toString() ==
                ['2025-06-27', '2025-07-04', '2025-07-11', '2025-07-18', '2025-07-25']
    }

    def 'BYMONTHDAY selects the days of BYWEEKNO without BYDAY'() {
        expect: 'the third day of the years that start on 26 June 2025, 16 June 2026 and 6 June 2027'
        dates('RSCALE=ISLAMIC;FREQ=YEARLY;BYWEEKNO=1;BYMONTHDAY=3', '2024-07-10', '2027-08-01')*.toString() ==
                ['2025-06-28', '2026-06-18', '2027-06-08']
    }

    def 'BYDAY limits the days of BYMONTHDAY in every month of a yearly rule'() {
        expect: 'the Fridays that are the 13th day of a month'
        dates('RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTHDAY=13;BYDAY=FR', '2025-01-01', '2027-12-31')*.toString() ==
                ['2025-04-11', '2025-09-05', '2026-01-02', '2027-06-18', '2027-11-12']
    }

    def 'a leap month that SKIP moves past the last month is in the next year'() {
        expect: 'the first day of 1447, 1449 and 1451, from the leap months of 1446, 1448 and 1450'
        dates('RSCALE=ISLAMIC;FREQ=YEARLY;INTERVAL=2;BYMONTH=12L;SKIP=FORWARD;BYMONTHDAY=1', '2025-01-01',
                '2030-12-31')*.toString() == ['2025-06-26', '2027-06-06', '2029-05-14']
    }

    def 'BYDAY can have several offsets for the same day: #rule'() {
        expect:
        dates("RSCALE=ISLAMIC;$rule", '2025-01-01', end)*.toString() == expected

        where: 'Rajab 1446 starts on 1 January and Shaban on 31 January 2025, and 1447 on 26 June 2025'
        rule                              | end          | expected
        'FREQ=MONTHLY;BYDAY=1FR,-1FR'     | '2025-02-28' | ['2025-01-03', '2025-01-24', '2025-01-31', '2025-02-28']
        'FREQ=YEARLY;BYDAY=1FR,20FR,-1FR' | '2026-12-31' | ['2025-06-20', '2025-06-27', '2025-11-07', '2026-06-12', '2026-06-19', '2026-10-30']
    }

    @Timeout(20)
    def 'the time to search does not depend on the number of BYDAY values'() {
        given: 'weeks that no year or month has'
        def days = (60..<20060).collect { "${it}MO" }.join(',')
        def seed = LocalDate.of(2025, 1, 1)

        expect:
        new Recur<LocalDate>("RSCALE=ISLAMIC;FREQ=$frequency;BYDAY=$days".toString()).getNextDate(seed, seed) == null
        new Recur<LocalDate>("RSCALE=ISLAMIC;FREQ=$frequency;BYDAY=$days,1MO".toString()).getNextDate(seed, seed) ==
                new Recur<LocalDate>("RSCALE=ISLAMIC;FREQ=$frequency;BYDAY=1MO".toString()).getNextDate(seed, seed)

        where:
        frequency << ['YEARLY', 'MONTHLY']
    }

    def 'a weekly rule includes a month that ends before the day of the week of DTSTART'() {
        expect: 'month 13 of 1726, from Monday 6 to Friday 10 September 2010, and of 1727, from 6 to 11 September 2011'
        dates('RSCALE=COPTIC;FREQ=WEEKLY;BYMONTH=13;BYDAY=MO,WE,FR', '2010-09-05', '2011-12-31')*.toString() ==
                ['2010-09-06', '2010-09-08', '2010-09-10', '2011-09-07', '2011-09-09']
    }

    def 'a daily rule is searched past the years without an occurrence'() {
        expect: 'the Fridays that are 30 Ramadan'
        dates('RSCALE=ISLAMIC;FREQ=DAILY;BYMONTH=9;BYMONTHDAY=30;BYDAY=FR;COUNT=3', '2025-01-01', '2060-12-31')
                *.toString() == ['2035-11-30', '2043-09-04', '2046-08-03']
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

    def 'a seed that SKIP or BYWEEKNO places in the period before it is the first occurrence and counted'() {
        given: 'day 30 of Sha\'ban moved to 1 Ramadan, and the last week of 1440, which ends in 1441'
        def seed = LocalDate.parse(start)
        def recur = new Recur<LocalDate>(rule + ';COUNT=3')

        expect:
        recur.getDates(seed, seed, seed.plusYears(5))*.toString() == expected
        recur.getNextDate(seed, seed.minusDays(1)) == seed
        recur.getNextDate(seed, LocalDate.parse(expected[1])) == LocalDate.parse(expected[2])
        recur.getNextDate(seed, LocalDate.parse(expected[2])) == null

        where:
        rule                                                      | start        | expected
        'RSCALE=ISLAMIC;FREQ=MONTHLY;SKIP=FORWARD;BYMONTHDAY=30'  | '2025-03-01' | ['2025-03-01', '2025-03-30', '2025-04-28']
        'RSCALE=ISLAMIC;FREQ=YEARLY;BYWEEKNO=-1;BYDAY=SA,SU'      | '2019-08-31' | ['2019-08-31', '2019-09-01', '2020-08-15']
    }

    @Timeout(10)
    def 'INTERVAL=0 is every period, including the one before the seed'() {
        expect:
        dates('RSCALE=ISLAMIC;FREQ=MONTHLY;INTERVAL=0;SKIP=FORWARD;BYMONTHDAY=30', '2025-03-01', '2025-04-28')
                *.toString() == ['2025-03-01', '2025-03-30', '2025-04-28']
    }

    def 'the period before the seed does not change the phase of INTERVAL'() {
        expect: 'the month of the seed, then every second month'
        dates('RSCALE=ISLAMIC;FREQ=MONTHLY;INTERVAL=2;SKIP=FORWARD;BYMONTHDAY=30', '2025-03-01', '2025-08-31')
                *.toString() == ['2025-03-30', '2025-05-28', '2025-07-25']
    }

    @Timeout(60)
    def 'time parts select the same as without RSCALE over a clock change: #rule from #start in #zone'() {
        given:
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of(zone))
        def end = seed.plusDays(4)
        def expected = new Recur<ZonedDateTime>(rule).getDates(seed, seed, end)
        def recur = new Recur<ZonedDateTime>("RSCALE=$rscale;$rule".toString())

        expect:
        !expected.empty
        recur.getDates(seed, seed, end) == expected
        recur.getNextDate(seed, seed.plusDays(1)) == expected.find { it > seed.plusDays(1) }

        where:
        [rscale, [zone, start], rule] << [
                ['ISLAMIC', 'COPTIC'],
                [['Australia/Lord_Howe', '2024-10-04T15:35'], ['Australia/Lord_Howe', '2010-04-01T15:40'],
                 ['America/New_York', '2024-03-08T15:35'], ['America/New_York', '2024-11-01T15:35'],
                 ['Africa/Cairo', '2024-04-24T15:35'], ['Africa/Cairo', '2024-10-30T15:35']],
                ['FREQ=HOURLY;BYHOUR=15', 'FREQ=HOURLY;INTERVAL=5;BYHOUR=0,2,23', 'FREQ=MINUTELY;INTERVAL=7;BYHOUR=1,15',
                 'FREQ=SECONDLY;INTERVAL=50;BYHOUR=2,15', 'FREQ=SECONDLY;INTERVAL=50;BYHOUR=2,15;BYMINUTE=5,40']
        ].combinations()
    }

    def 'an hour after a clock change of 30 minutes is not missed'() {
        given:
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of('Australia/Lord_Howe'))

        expect:
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=HOURLY;BYHOUR=15').getDates(seed, seed, seed.plusDays(4))
                *.toOffsetDateTime()*.toString().contains(expected)

        where:
        start              | expected
        '2024-10-04T15:35' | '2024-10-06T15:05+11:00'
        '2010-04-01T15:40' | '2010-04-04T15:10+10:30'
    }

    def 'an included hour that a clock change goes back to is not missed'() {
        given: 'a clock that goes back from 00:01 on Sunday to 23:01 on Saturday'
        def seed = ZonedDateTime.of(2008, 11, 1, 23, 58, 0, 0, ZoneId.of('America/St_Johns'))

        expect:
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=MINUTELY;BYHOUR=23;BYMINUTE=2,58')
                .getDates(seed, seed, seed.plusHours(3))*.toOffsetDateTime()*.toString() ==
                ['2008-11-01T23:58-02:30', '2008-11-01T23:02-03:30', '2008-11-01T23:58-03:30']
    }

    def 'a date that a clock change repeats is returned and counted once: #rule in #zone'() {
        given:
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of(zone))
        def end = seed.plusYears(1)
        def recur = new Recur<ZonedDateTime>("RSCALE=ISLAMIC;$rule;COUNT=$count".toString())
        def found = recur.getDates(seed, seed, end)

        expect:
        found.size() == count
        found.toSet().size() == count
        found.last().toLocalDateTime().toString() == last
        found == new Recur<ZonedDateTime>("$rule;COUNT=$count".toString()).getDates(seed, seed, end)

        and: 'also without COUNT'
        new Recur<ZonedDateTime>("RSCALE=ISLAMIC;$rule".toString()).getDates(seed, seed, found.last()) == found

        where:
        rule                        | count | start                 | zone                  | last
        'FREQ=DAILY'                | 5     | '2011-12-28T09:00'    | 'Pacific/Apia'        | '2012-01-02T09:00'
        'FREQ=DAILY;BYDAY=SA'       | 3     | '2011-12-24T09:00'    | 'Pacific/Apia'        | '2012-01-07T09:00'
        'FREQ=HOURLY;BYMINUTE=0,30' | 8     | '2024-04-07T00:15'    | 'Australia/Lord_Howe' | '2024-04-07T03:30'
        'FREQ=HOURLY;BYMINUTE=15'   | 4     | '2007-12-09T01:15'    | 'America/Caracas'     | '2007-12-09T04:15'
        'FREQ=WEEKLY;BYDAY=FR'      | 4     | '2011-12-16T09:00'    | 'Pacific/Apia'        | '2012-01-13T09:00'
        'FREQ=DAILY;BYHOUR=9,17'    | 8     | '2011-12-28T09:00'    | 'Pacific/Apia'        | '2012-01-01T17:00'
        // a clock that goes back a day, from 15:33:32
        'FREQ=HOURLY;BYMINUTE=0'    | 30    | '1867-10-18T14:40'    | 'America/Juneau'      | '1867-10-18T21:00'
        // a clock that goes back 82 seconds, from midnight
        'FREQ=MINUTELY;BYSECOND=0'  | 5     | '1919-02-28T23:55:10' | 'Africa/Monrovia'     | '1919-02-28T23:59'
    }

    def 'a day that a zone skips is ignored: #rule'() {
        given: 'a zone without Friday 30 December 2011, 5 Safar 1433'
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of('Pacific/Apia'))

        expect:
        new Recur<ZonedDateTime>("RSCALE=ISLAMIC;$rule".toString()).getDates(seed, seed, seed.plusYears(5))
                *.toLocalDate()*.toString().take(3) == expected

        and: 'the day is an occurrence in another zone'
        dates("RSCALE=ISLAMIC;$rule", start.substring(0, 10), '2012-01-31').contains(LocalDate.of(2011, 12, 30))

        where:
        rule                                 | start              | expected
        'FREQ=DAILY;INTERVAL=2'              | '2011-12-26T09:00' | ['2011-12-26', '2011-12-28', '2012-01-01']
        'FREQ=WEEKLY;BYDAY=FR'               | '2011-12-23T09:00' | ['2011-12-23', '2012-01-06', '2012-01-13']
        'FREQ=WEEKLY;WKST=SA;BYDAY=MO,FR'    | '2011-12-23T09:00' | ['2011-12-23', '2011-12-26', '2012-01-02']
        'FREQ=MONTHLY;BYDAY=FR'              | '2011-12-23T09:00' | ['2011-12-23', '2012-01-06', '2012-01-13']
        'FREQ=MONTHLY;BYMONTHDAY=4,5,7'      | '2011-12-28T09:00' | ['2011-12-29', '2012-01-01', '2012-01-27']
        'FREQ=YEARLY;BYYEARDAY=34,35,37'     | '2011-12-28T09:00' | ['2011-12-29', '2012-01-01', '2012-12-18']
        'FREQ=YEARLY;BYWEEKNO=5;BYDAY=TH,FR' | '2011-12-28T09:00' | ['2011-12-29', '2012-12-13', '2012-12-14']
    }

    def 'a zone that skips the time of DTSTART does not change other dates: #rule in #zone'() {
        given:
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of(zone))
        def recur = new Recur<ZonedDateTime>("RSCALE=$rule".toString())
        def first = LocalDateTime.parse(expected.first()).atZone(seed.zone)
        def last = LocalDateTime.parse(expected.last()).atZone(seed.zone)

        expect: 'the same dates wherever the search starts'
        [seed, first.minusDays(100), first].every { from ->
            recur.getDates(seed, from, last).findAll { !it.isBefore(first) }*.toLocalDateTime()*.toString() == expected
        }
        recur.getNextDate(seed, first.minusSeconds(1)) == first

        where:
        rule                                                      | start              | zone                  | expected
        // the first day of a week, and so of the week that is searched after it
        'ISLAMIC;FREQ=WEEKLY;WKST=SU;BYDAY=SA;BYMONTH=4'          | '2012-03-10T02:30' | 'America/New_York'    | ['2014-02-01T02:30', '2014-02-08T02:30']
        // a clock that goes forward over midnight
        'ISLAMIC;FREQ=WEEKLY;BYDAY=SA;BYHOUR=9'                   | '2025-03-15T23:30' | 'America/Nuuk'        | ['2025-03-22T09:30', '2025-03-29T09:30', '2025-04-05T09:30']
        'ISLAMIC;FREQ=MONTHLY;BYDAY=SA;BYHOUR=9;BYSETPOS=-1'      | '2025-01-25T23:30' | 'America/Nuuk'        | ['2025-02-22T09:30', '2025-03-29T09:30']
        'ISLAMIC;FREQ=WEEKLY;BYDAY=FR;BYHOUR=9'                   | '2018-04-20T23:45' | 'Asia/Pyongyang'      | ['2018-04-27T09:45', '2018-05-04T09:45', '2018-05-11T09:45']
        // changes of part of an hour
        'COPTIC;FREQ=WEEKLY;INTERVAL=2;BYDAY=SU;BYHOUR=9;WKST=WE' | '2023-02-21T02:15' | 'Australia/Lord_Howe' | ['2023-10-01T09:15', '2023-10-15T09:15']
        'ISLAMIC-CIVIL;FREQ=DAILY;BYHOUR=23'                      | '2023-11-03T02:15' | 'Australia/Lord_Howe' | ['2024-10-05T23:15', '2024-10-06T23:15', '2024-10-07T23:15']
        'ISLAMIC-TBLA;FREQ=WEEKLY;BYDAY=SU;BYHOUR=9'              | '2016-04-10T02:45' | 'America/Caracas'     | ['2016-04-24T09:45', '2016-05-01T09:45', '2016-05-08T09:45']
        'ISLAMIC-TBLA;FREQ=YEARLY;BYDAY=WE;BYHOUR=2'              | '1985-04-29T00:10' | 'Asia/Kathmandu'      | ['1986-01-01T02:10']
    }

    def 'a time that a zone skips is moved by the length of the clock change: #rule'() {
        given:
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of(zone))

        expect:
        new Recur<ZonedDateTime>("RSCALE=ISLAMIC;$rule".toString()).getDates(seed, seed, LocalDateTime.parse(end)
                .atZone(seed.zone))*.toLocalDateTime()*.toString() == expected

        where:
        rule                                    | start              | end                | zone               | expected
        'FREQ=DAILY'                            | '2024-03-09T02:30' | '2024-03-11T02:30' | 'America/New_York' | ['2024-03-09T02:30', '2024-03-10T03:30', '2024-03-11T02:30']
        // also past midnight, in order with the times of the next day
        'FREQ=WEEKLY;BYDAY=SA'                  | '2025-03-22T23:30' | '2025-04-05T23:30' | 'America/Nuuk'     | ['2025-03-22T23:30', '2025-03-30T00:30', '2025-04-05T23:30']
        'FREQ=DAILY;BYHOUR=0,23;BYMINUTE=10,50' | '2025-03-29T00:50' | '2025-03-30T00:30' | 'America/Nuuk'     | ['2025-03-29T00:50', '2025-03-30T00:10']
        'FREQ=DAILY;BYHOUR=0,23;BYMINUTE=10,50' | '2025-03-29T00:50' | '2025-03-30T23:10' | 'America/Nuuk'     | ['2025-03-29T00:50', '2025-03-30T00:10', '2025-03-30T00:50', '2025-03-30T23:10']
    }

    def 'a search that ends the day after one that a zone skips includes it: #rule until #end'() {
        given:
        def seed = LocalDateTime.parse(start).atZone(ZoneId.of(zone))
        def until = Instant.parse(end)
        def utc = until.toString().replaceAll('[-:]', '')

        expect: 'the same dates for the end of the search and for UNTIL'
        new Recur<ZonedDateTime>("RSCALE=$rule".toString()).getDates(seed, seed, until.atZone(seed.zone))
                *.toLocalDateTime()*.toString() == expected
        new Recur<ZonedDateTime>("RSCALE=$rule;UNTIL=$utc".toString()).getDates(seed, seed, seed.plusYears(1))
                *.toLocalDateTime()*.toString() == expected

        where:
        rule                                | start              | zone                | end                    | expected
        'ISLAMIC;FREQ=DAILY;BYHOUR=2'       | '2011-12-27T09:00' | 'Pacific/Apia'      | '2011-12-30T18:00:00Z' | ['2011-12-28T02:00', '2011-12-29T02:00', '2011-12-31T02:00']
        'ISLAMIC;FREQ=DAILY;BYHOUR=0'       | '2011-12-27T09:00' | 'Pacific/Apia'      | '2011-12-30T10:00:00Z' | ['2011-12-28T00:00', '2011-12-29T00:00', '2011-12-31T00:00']
        'COPTIC;FREQ=DAILY;BYHOUR=0,1,2,3'  | '1993-08-19T09:00' | 'Pacific/Kwajalein' | '1993-08-21T14:22:00Z' | ['1993-08-20T00:00', '1993-08-20T01:00', '1993-08-20T02:00', '1993-08-20T03:00', '1993-08-22T00:00', '1993-08-22T01:00', '1993-08-22T02:00']
    }

    def 'a search from the end of a day that a clock change makes longer includes it'() {
        given: 'a day of 25 hours, Sunday 2 November 2025'
        def seed = ZonedDateTime.of(2025, 10, 1, 23, 30, 0, 0, ZoneId.of('America/New_York'))
        def last = seed.withMonth(11).withDayOfMonth(2)

        expect:
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=DAILY').getDates(seed, last, last) == [last]
    }

    def 'BYSETPOS counts the dates of a period after a zone moved them'() {
        given: 'a zone where 02:00 on 9 March 2025 is moved to 03:00, so that day has one date'
        def seed = ZonedDateTime.of(2025, 3, 8, 9, 0, 0, 0, ZoneId.of('America/New_York'))

        expect:
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=DAILY;BYHOUR=2,3;BYSETPOS=2')
                .getDates(seed, seed, seed.plusDays(3))*.toLocalDateTime()*.toString() ==
                ['2025-03-10T03:00', '2025-03-11T03:00']
    }

    def 'a weekly rule includes a month that starts on the last day of a week'() {
        given: 'Sunday 6 June 2027, 1 Muharram 1449'
        def seed = LocalDateTime.of(2025, 1, 6, 9, 0)

        expect:
        new Recur<LocalDateTime>('RSCALE=ISLAMIC;FREQ=WEEKLY;BYDAY=SU;BYMONTH=1')
                .getDates(seed, LocalDateTime.of(2027, 1, 1, 0, 0), LocalDateTime.of(2027, 6, 14, 0, 0))
                *.toLocalDate()*.toString() == ['2027-06-06', '2027-06-13']
    }

    def 'an included day that a clock change goes back to is not missed'() {
        given: 'a clock that goes back from 00:01 on Sunday to 23:01 on Saturday'
        def seed = ZonedDateTime.of(2008, 11, 1, 23, 58, 0, 0, ZoneId.of('America/St_Johns'))

        expect:
        new Recur<ZonedDateTime>("RSCALE=ISLAMIC;FREQ=MINUTELY;BYDAY=SA$part".toString())
                .getDates(seed, seed, seed.plusHours(3)).size() == 2 + 59

        where:
        part << ['', ';BYHOUR=23']
    }

    @Timeout(30)
    def 'an hourly rule is searched past a yearly clock change at the start of a year'() {
        given: 'a zone with summer time from October until 1 January'
        def winter = ZoneOffsetTransitionRule.of(java.time.Month.JANUARY, 1, null, LocalTime.MIDNIGHT, false,
                ZoneOffsetTransitionRule.TimeDefinition.WALL, ZoneOffset.UTC, ZoneOffset.ofHours(1), ZoneOffset.UTC)
        def summer = ZoneOffsetTransitionRule.of(java.time.Month.OCTOBER, 1, null, LocalTime.of(2, 0), false,
                ZoneOffsetTransitionRule.TimeDefinition.WALL, ZoneOffset.UTC, ZoneOffset.UTC, ZoneOffset.ofHours(1))
        def rules = ZoneRules.of(ZoneOffset.UTC, ZoneOffset.UTC, [],
                [summer.createTransition(2023), winter.createTransition(2024)], [winter, summer])
        def pool = ZoneRulesProviderImpl.INSTANCE.zoneIdPool
        def zoneRules = [:]
        def registry = Stub(TimeZoneRegistry) { getZoneRules() >> zoneRules }
        def zoneId = pool.allocate(registry)
        zoneRules[zoneId] = rules
        def seed = LocalDateTime.of(2024, 12, 20, 9, 0).atZone(ZoneId.of(zoneId))

        expect: '1 Ramadan 1446 is on 2025-03-01'
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=HOURLY;BYMONTH=9;BYMONTHDAY=1;BYHOUR=9;COUNT=1')
                .getDates(seed, seed, seed.plusYears(1))*.toLocalDateTime() == [LocalDateTime.of(2025, 3, 1, 9, 0)]

        cleanup:
        pool.release(zoneId)
    }

    def 'a search includes a date earlier in the period than the time of the seed: #rule'() {
        given:
        def seed = LocalDateTime.parse('2025-01-01T09:10')
        def recur = new Recur<LocalDateTime>(rule)

        expect:
        recur.getNextDate(seed, LocalDateTime.parse(start)) == LocalDateTime.parse(next)
        recur.getDates(seed, LocalDateTime.parse(next), LocalDateTime.parse(next)) == [LocalDateTime.parse(next)]

        where:
        rule                                                                 | start              | next
        'RSCALE=ISLAMIC;FREQ=DAILY;BYHOUR=9,17'                              | '2025-01-10T12:00' | '2025-01-10T17:10'
        'RSCALE=ISLAMIC;FREQ=HOURLY;BYMINUTE=0,50'                           | '2025-01-10T12:40' | '2025-01-10T12:50'
        'RSCALE=ISLAMIC;FREQ=WEEKLY;BYDAY=SU'                                | '2025-01-11T12:00' | '2025-01-12T09:10'
        'RSCALE=ISLAMIC;FREQ=WEEKLY;BYDAY=SU;BYHOUR=9,17'                    | '2025-01-19T12:00' | '2025-01-19T17:10'
        'RSCALE=ISLAMIC;FREQ=MONTHLY;BYMONTHDAY=30;SKIP=FORWARD;BYHOUR=9,17' | '2025-03-01T12:00' | '2025-03-01T17:10'
    }

    def 'a period past the range of the calendar ends the search: #rule'() {
        given:
        def seed = LocalDate.of(2025, 1, 1)
        def recur = new Recur<LocalDate>("RSCALE=$rscale;$rule".toString())

        expect: 'DTSTART, as without RSCALE'
        recur.getDates(seed, seed, LocalDate.of(2030, 1, 1)) == [seed]
        new Recur<LocalDate>(recur.toString() + ';COUNT=1').getDates(seed, seed, LocalDate.of(2030, 1, 1)) == [seed]
        recur.getNextDate(seed, seed.minusDays(1)) == seed
        recur.getNextDate(seed, LocalDate.of(999_000, 1, 1)) == null

        where:
        [rscale, rule] << [['ISLAMIC', 'ISLAMIC-CIVIL', 'ISLAMIC-TBLA', 'COPTIC'],
                           ['FREQ=YEARLY;INTERVAL=1000000', 'FREQ=YEARLY;INTERVAL=2147483647',
                            'FREQ=MONTHLY;INTERVAL=2147483647', 'FREQ=WEEKLY;INTERVAL=2147483647',
                            'FREQ=DAILY;INTERVAL=2147483647;BYMONTH=1,2,3,4,5,6,7,8,9,10,11,12']].combinations()
    }

    def 'an hourly period past the range of the calendar or of the temporal type ends the search: #seed'() {
        given:
        def recur = new Recur('RSCALE=ISLAMIC;FREQ=HOURLY;INTERVAL=2147483647')
        def interval = Duration.ofHours(Integer.MAX_VALUE)

        expect:
        recur.getDates(seed, seed, seed + interval) == [seed, seed + interval]
        recur.getNextDate(seed, seed + interval.multipliedBy(last - 1)) == seed + interval.multipliedBy(last)
        recur.getNextDate(seed, seed + interval.multipliedBy(last)) == null

        where: 'the last period before 360 million days from 1970, or before the last Instant'
        seed                                  | last
        LocalDateTime.of(2025, 1, 1, 9, 0)    | 4
        Instant.parse('2025-01-01T09:00:00Z') | Duration.between(seed, Instant.MAX).toHours().intdiv(Integer.MAX_VALUE)
    }

    def 'a seed past the range of the calendar has no occurrences: #rule'() {
        given:
        def recur = new Recur<LocalDate>("RSCALE=COPTIC;$rule".toString())

        expect:
        recur.getDates(seed, seed, seed) == []
        recur.getNextDate(seed, seed) == null

        where:
        [rule, seed] << [['FREQ=YEARLY', 'FREQ=MONTHLY', 'FREQ=WEEKLY', 'FREQ=DAILY'],
                         [LocalDate.MAX, LocalDate.MIN.plusYears(2)]].combinations()
    }

    def 'the number of periods without dates that are searched is configured and starts again after a date'() {
        given: 'a rule with 11 months without dates between those with one'
        System.setProperty(Recur.KEY_MAX_INCREMENT_COUNT, max)
        def recur = new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=MONTHLY;BYMONTH=9;BYMONTHDAY=1')
        def seed = LocalDate.of(2025, 3, 1)

        expect:
        recur.getDates(seed, seed, LocalDate.of(2028, 12, 31))*.toString() == expected

        cleanup:
        System.clearProperty(Recur.KEY_MAX_INCREMENT_COUNT)

        where:
        max  | expected
        '10' | ['2025-03-01']
        '11' | ['2025-03-01', '2026-02-18', '2027-02-08', '2028-01-28']
        // no maximum
        '0'  | ['2025-03-01', '2026-02-18', '2027-02-08', '2028-01-28']
        '-1' | ['2025-03-01', '2026-02-18', '2027-02-08', '2028-01-28']
    }

    def 'the days of one period are limited'() {
        given:
        System.setProperty(Recur.KEY_MAX_CANDIDATES, '29')
        def seed = LocalDate.of(2025, 1, 1)

        when: 'every day of a month of 30 days'
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR,SA,SU').getDates(seed, seed,
                seed.plusYears(1))

        then:
        def e = thrown(IllegalArgumentException)
        e.message.contains('select days make 30 candidates')
        e.message.contains(Recur.KEY_MAX_CANDIDATES)

        cleanup:
        System.clearProperty(Recur.KEY_MAX_CANDIDATES)
    }

    def 'a maximum of #max is no limit to the days of one period'() {
        given:
        System.setProperty(Recur.KEY_MAX_CANDIDATES, max)
        def seed = LocalDate.of(2025, 1, 1)

        expect: 'every day of a month of 30 days'
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=MONTHLY;BYDAY=MO,TU,WE,TH,FR,SA,SU').getDates(seed, seed,
                seed.plusDays(29)).size() == 30

        cleanup:
        System.clearProperty(Recur.KEY_MAX_CANDIDATES)

        where:
        max << ['0', '-1']
    }

    def 'the end of the period is required, as without RSCALE: #rule'() {
        given:
        def seed = LocalDate.of(2025, 1, 1)

        when: 'the stream is not read'
        new Recur<LocalDate>(rule).getDatesAsStream(seed, seed, null, 1)

        then:
        thrown(NullPointerException)

        where:
        rule << ['RSCALE=ISLAMIC;FREQ=DAILY', 'RSCALE=COPTIC;FREQ=YEARLY;COUNT=2']
    }

    def 'a search ends if the thread is interrupted'() {
        given:
        def seed = LocalDate.of(2025, 1, 1)
        Thread.currentThread().interrupt()

        when:
        new Recur<LocalDate>('RSCALE=ISLAMIC;FREQ=DAILY').getDates(seed, seed, seed.plusDays(2))

        then:
        def e = thrown(RuntimeException)
        e.message.contains('interrupted')

        cleanup:
        Thread.interrupted()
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

    def 'a UTC instant has the date of the default time zone with relaxed validation'() {
        given:
        def defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone(zone))
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION, true)
        def seed = Instant.parse('2025-01-01T09:00:00Z')

        expect: 'the first days of the months from Rajab to Shawwal 1446'
        new Recur<Instant>('RSCALE=ISLAMIC;FREQ=DAILY;BYMONTHDAY=1').getDates(seed, seed, seed + Duration.ofDays(90))
                *.toString() == expected.collect { it + 'T09:00:00Z' }

        cleanup:
        CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION)
        TimeZone.setDefault(defaultZone)

        where:
        zone               | expected
        'UTC'              | ['2025-01-01', '2025-01-31', '2025-03-01', '2025-03-30']
        // 23:00 on the day before
        'Pacific/Honolulu' | ['2025-01-02', '2025-02-01', '2025-03-02', '2025-03-31']
    }

    def 'BYHOUR expands each date and BYSETPOS selects from them'() {
        given:
        def seed = LocalDate.of(2025, 3, 1).atTime(4, 0).atZone(CAIRO)

        expect:
        new Recur<ZonedDateTime>('RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1,2;BYHOUR=4,18;BYSETPOS=1,-1;COUNT=3')
                .getDates(seed, seed, seed.plusYears(3))*.toLocalDateTime()*.toString() ==
                ['2025-03-01T04:00', '2025-03-02T18:00', '2026-02-18T04:00']
    }

    def 'RSCALE=#rscale;FREQ=YEARLY accepts #part and rejects #invalid, as the Umm al-Qura calendar'() {
        when:
        new Recur<LocalDate>("RSCALE=$rscale;FREQ=YEARLY;$part".toString())

        then:
        noExceptionThrown()

        when:
        new Recur<LocalDate>("RSCALE=ISLAMIC-UMALQURA;FREQ=YEARLY;$invalid".toString())

        then:
        def expected = thrown(IllegalArgumentException)

        when:
        new Recur<LocalDate>("RSCALE=$rscale;FREQ=YEARLY;$invalid".toString())

        then:
        def e = thrown(IllegalArgumentException)
        e.message == expected.message

        where:
        [rscale, [part, invalid]] << [['ISLAMIC-CIVIL', 'ISLAMIC-TBLA'],
                                      [['BYMONTHDAY=-30,30', 'BYMONTHDAY=31'], ['BYYEARDAY=-355,355', 'BYYEARDAY=356'],
                                       ['BYSETPOS=-355,355', 'BYSETPOS=356'], ['BYWEEKNO=-53,53', 'BYWEEKNO=54'],
                                       ['BYMONTH=1,12', 'BYMONTH=13'], ['BYHOUR=0,23', 'BYHOUR=24']]].combinations()
    }
}
