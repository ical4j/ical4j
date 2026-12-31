package net.fortuna.ical4j.model

import net.fortuna.ical4j.util.Dates
import spock.lang.Specification
import spock.lang.Unroll

class WeekDaySpec extends Specification {

    @Unroll
    def 'assert result of getNegativeMonthlyOffset'() {

        expect: 'returned result matches expected'
        java.util.Calendar cal = Dates.getCalendarInstance(date)
        cal.setTime(date)
        WeekDay.getNegativeMonthlyOffset(cal) as String == expected

        where:
        date                    | expected
        new Date('20180228')    | '-1WE'
        new Date('20180221')    | '-2WE'
        new Date('20191130')    | '-1SA'
    }

    def 'assert parsing weekday value'() {
        expect: 'parsed value matches expected'
        new WeekDay(weekdayString).toString().equalsIgnoreCase(expected)

        where:
        weekdayString   | expected
        'mo'            | 'mo'
        'Tu'            | 'Tu'
        'WE'            | 'WE'
        '-1Th'            | '-1Th'
        '+2fr'            | '2fr'
        '-3SA'            | '-3SA'
        'Su'            | 'Su'
        '53MO'          | '53MO'
        '-53MO'         | '-53MO'
    }

    @Unroll
    def 'assert parsing weekday value with an out-of-range offset [#weekdayString] is rejected'() {
        when: 'a weekday with an offset outside the ordwk range of RFC 5545 section 3.3.10 is parsed'
        new WeekDay(weekdayString)

        then: 'it is rejected, rather than being read as a plain weekday or never matching'
        thrown(IllegalArgumentException)

        where:
        weekdayString << ['0MO', '+0MO', '-0MO', '54MO', '-54MO', '999MO']
    }

    def 'assert a recurrence rule with an out-of-range BYDAY offset is rejected'() {
        when:
        new Recur(rule)

        then:
        thrown(IllegalArgumentException)

        where:
        rule << ['FREQ=MONTHLY;BYDAY=0MO', 'FREQ=YEARLY;BYDAY=54MO']
    }
}
