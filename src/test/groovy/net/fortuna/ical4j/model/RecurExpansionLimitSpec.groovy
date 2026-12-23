package net.fortuna.ical4j.model

import spock.lang.Specification
import spock.lang.Timeout

import java.time.ZoneOffset
import java.time.ZonedDateTime

/**
 * Repeated BY* values and the limit on the candidates of one recurrence period (GHSA-jxfm-j6rg-c6rr).
 */
class RecurExpansionLimitSpec extends Specification {

    static final ZonedDateTime SEED = ZonedDateTime.of(2024, 1, 1, 0, 0, 0, 0, ZoneOffset.UTC)

    static String repeat(String value, int times) {
        ([value] * times).join(',')
    }

    static String range(int from, int to) {
        (from..to).join(',')
    }

    @Timeout(10)
    def 'repeated values in expanding BY* parts do not multiply the candidates of a period'() {
        given: 'a daily rule repeating one value 600 times in each of BYHOUR, BYMINUTE and BYSECOND'
        def recur = new Recur<ZonedDateTime>("FREQ=DAILY;BYHOUR=${repeat('9', 600)};BYMINUTE=${repeat('30', 600)};"
                + "BYSECOND=${repeat('0', 600)}")

        expect: 'one occurrence a day, as without the repeats'
        recur.getDates(SEED, SEED, SEED.plusDays(3).minusSeconds(1)) ==
                (0..2).collect { SEED.plusDays(it).withHour(9).withMinute(30) }
    }

    @Timeout(10)
    def 'repeated values in a limiting BY* part select as without the repeats'() {
        given:
        def recur = new Recur<ZonedDateTime>("FREQ=SECONDLY;BYSECOND=${repeat('15', 5000)}")

        expect:
        recur.getDates(SEED, SEED, SEED.plusMinutes(3).minusSeconds(1)) ==
                (0..2).collect { SEED.plusMinutes(it).withSecond(15) }
    }

    def 'repeated values are kept in the rule as parsed'() {
        expect:
        new Recur<ZonedDateTime>('FREQ=DAILY;BYHOUR=9,9,10').hourList == [9, 9, 10]
        new Recur<ZonedDateTime>('FREQ=DAILY;BYHOUR=9,9,10').toString() == 'FREQ=DAILY;BYHOUR=9,9,10'
    }

    def 'a rule within the limit expands in full'() {
        given: 'every second of a day, 86,400 candidates in one period'
        def recur = new Recur<ZonedDateTime>("FREQ=DAILY;BYHOUR=${range(0, 23)};BYMINUTE=${range(0, 59)};"
                + "BYSECOND=${range(0, 59)}")

        expect:
        recur.getDates(SEED, SEED, SEED.plusDays(1).minusSeconds(1)).size() == 86_400
    }

    @Timeout(10)
    def 'a rule expanding one period beyond the limit throws before building the candidates'() {
        given: 'every second of every day of the year, 31,622,400 candidates in one period'
        def recur = new Recur<ZonedDateTime>("FREQ=YEARLY;BYMONTHDAY=${range(1, 31)};BYHOUR=${range(0, 23)};"
                + "BYMINUTE=${range(0, 59)};BYSECOND=${range(0, 59)}")

        when:
        recur.getDates(SEED, SEED, SEED.plusDays(1))

        then:
        def e = thrown(IllegalArgumentException)
        e.message.contains(Recur.KEY_MAX_CANDIDATES)
    }

    def 'the limit applies to getNextDate'() {
        given:
        def recur = new Recur<ZonedDateTime>("FREQ=YEARLY;BYMONTHDAY=${range(1, 31)};BYHOUR=${range(0, 23)};"
                + "BYMINUTE=${range(0, 59)};BYSECOND=${range(0, 59)}")

        when:
        recur.getNextDate(SEED, SEED)

        then:
        thrown(IllegalArgumentException)
    }

    def 'BYDAY counts as expanding to every week of the year in a plain yearly rule'() {
        given: 'seven days of the week, each up to 53 times a year, at every minute of an hour: 22,260'
        def recur = new Recur<ZonedDateTime>("FREQ=YEARLY;BYDAY=MO,TU,WE,TH,FR,SA,SU;BYMINUTE=${range(0, 59)}")

        expect:
        recur.getDates(SEED, SEED, SEED.plusHours(1).minusSeconds(1)).size() == 60
    }
}
