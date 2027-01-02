package net.fortuna.ical4j.model

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.data.ParserException
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Shared
import spock.lang.Specification
import spock.lang.Timeout
import spock.lang.Unroll

import java.time.*

class ZoneRulesBuilderTest extends Specification {

    @Shared
    TimeZoneRegistry timeZoneRegistry = TimeZoneRegistryFactory.instance.createRegistry()

    @Unroll
    def 'test build rules'() {
        given: 'a local date-time'
        def localDate = LocalDate.ofYearDay(Year.now().value, dayOfYear).atStartOfDay()

        expect: 'rule definitions match expected'
        def zonerules = new ZoneRulesBuilder()
                .vTimeZone(timeZoneRegistry.getTimeZone(tzId).getVTimeZone()).build()
        zonerules.getOffset(localDate) == expectedOffset

        and:
        Instant localInstant = localDate.toInstant(expectedOffset)
        zonerules.isDaylightSavings(localInstant) == java.util.TimeZone.getTimeZone(tzId)
                .inDaylightTime(java.util.Date.from(localInstant))

        where:
        tzId                    | dayOfYear     | expectedOffset
        'UTC'                   | 1             | ZoneOffset.UTC
        'Australia/Melbourne'   | 1             | ZoneOffset.ofHours(11)
        'Australia/Melbourne'   | 180           | ZoneOffset.ofHours(10)
        'Europe/Lisbon'         | 1             | ZoneOffset.UTC
        'Europe/London'         | 1             | ZoneOffset.UTC
        'Europe/Madrid'         | 1             | ZoneOffset.ofHours(1)
        'America/Los_Angeles'   | 1             | ZoneOffset.ofHours(-8)
        'America/Los_Angeles'   | 180           | ZoneOffset.ofHours(-7)
        'Pacific/Tahiti'   | 1           | ZoneOffset.ofHours(-10)
        'Pacific/Midway'   | 1           | ZoneOffset.ofHours(-11)
        'Asia/Tokyo'       | 1           | ZoneOffset.ofHours(9)
        'Asia/Tokyo'       | 180         | ZoneOffset.ofHours(9)
        'Asia/Shanghai'    | 180         | ZoneOffset.ofHours(8)
    }

    @Unroll
    def 'verify date in daylight time for timezone: #date #timezone'() {
        expect: 'specified date is in daylight time'
        def tz = timeZoneRegistry.getTimeZone(timezone)
        def zonerules = new ZoneRulesBuilder().vTimeZone(tz.getVTimeZone()).build()

        def instant = Instant.from(TemporalAdapter.parse(date).toLocalTime())
        zonerules.isDaylightSavings(instant) == inDaylightTime

        and:
        zonerules.getDaylightSavings(instant) == Duration.parse(savings)

        where:
        date				| timezone					| inDaylightTime    | savings
        '20110328T110000'	| 'America/Los_Angeles'		| true              | 'PT1H'
        '20231214T170000'	| 'America/Los_Angeles'		| false             | 'PT0S'
        '20110328T110000'	| 'Australia/Melbourne'		| true              | 'PT1H'
        '20110228T110000'	| 'Europe/London'		    | false             | 'PT0S'
        '20231115T083000'	| 'America/Sao_Paulo'		| false             | 'PT0S'
        '20271101T140000'	| 'Australia/Sydney'		| true              | 'PT1H'
        '20270901T140000'	| 'Australia/Sydney'		| false             | 'PT0S'
    }

    def 'test zoneid offsets'() {
        given: 'a zone rules definition'
        def zonerules = new ZoneRulesBuilder()
                .vTimeZone(timeZoneRegistry.getTimeZone(tzId).getVTimeZone()).build()

        expect: 'offset matches expected for given date'
        zonerules.getOffset(localDate) == expectedOffset

        where:
        tzId                    | localDate                                     | expectedOffset
        'America/Los_Angeles'   | LocalDateTime.of(2023, 12, 14, 17, 0, 0, 0)   | ZoneOffset.ofHours(-8)
    }

    /**
     * Zones that abolished DST, where the expired DAYLIGHT RRULE sits beside an observance with no RRULE
     * (only an RDATE, or a single DTSTART). Such an observance has nothing to expire and must not stop the
     * expired-rule guard from applying (issue #903). Expected offsets are fixed facts, not the JDK's tzdb.
     */
    @Unroll
    def 'zone that abolished DST keeps its standard offset: #tzId #instant'() {
        given: 'zone rules built from the bundled definition'
        def zonerules = new ZoneRulesBuilder()
                .vTimeZone(timeZoneRegistry.getTimeZone(tzId).getVTimeZone()).build()

        expect: 'the offset is the standard offset all year'
        zonerules.getOffset(Instant.parse(instant)) == ZoneOffset.of(expectedOffset)

        where:
        tzId                    | instant                   | expectedOffset
        'Europe/Moscow'         | '2026-01-15T12:00:00Z'    | '+03:00'  // DST abolished 2011, permanent +03 since 2014
        'Europe/Moscow'         | '2026-07-01T12:00:00Z'    | '+03:00'
        'America/Costa_Rica'    | '2026-01-15T12:00:00Z'    | '-06:00'  // DST last observed 1991-92
        'America/Costa_Rica'    | '2026-07-01T12:00:00Z'    | '-06:00'
        'America/Santo_Domingo' | '2026-01-15T12:00:00Z'    | '-04:00'  // no DST since 2000
        'America/Santo_Domingo' | '2026-12-15T12:00:00Z'    | '-04:00'
        'Australia/Darwin'      | '2026-01-15T12:00:00Z'    | '+09:30'  // no DST since 1944
        'Australia/Darwin'      | '2026-07-01T12:00:00Z'    | '+09:30'
        'America/Sao_Paulo'     | '2026-01-15T12:00:00Z'    | '-03:00'  // DST abolished 2019
        'America/Sao_Paulo'     | '2026-07-01T12:00:00Z'    | '-03:00'
        'Europe/Istanbul'       | '2026-01-15T12:00:00Z'    | '+03:00'  // permanent +03 since 2016
        'Europe/Istanbul'       | '2026-07-01T12:00:00Z'    | '+03:00'
    }

    @Unroll
    def 'a repeated STANDARD onset sets the standard offset at the transition instant in #tzId on #whenUtc'() {
        given:
        def rules = TimeZoneRegistry.getGlobalZoneId(tzId).rules
        def instant = Instant.parse(whenUtc)

        expect:
        rules.getOffset(instant) == ZoneOffset.of(wall)
        rules.getStandardOffset(instant) == ZoneOffset.of(standard)
        rules.getDaylightSavings(instant) == Duration.ofHours(savings)
        rules.isDaylightSavings(instant) == (savings != 0)

        where:
        tzId              | whenUtc                | wall     | standard | savings
        'Europe/Moscow'   | '2014-10-25T21:59:59Z' | '+04:00' | '+04:00' | 0
        'Europe/Moscow'   | '2014-10-25T22:00:00Z' | '+03:00' | '+03:00' | 0
        'Europe/Istanbul' | '2016-09-06T20:59:59Z' | '+03:00' | '+02:00' | 1
        'Europe/Istanbul' | '2016-09-06T21:00:00Z' | '+03:00' | '+03:00' | 0
        'Asia/Almaty'     | '2024-02-29T17:59:59Z' | '+06:00' | '+06:00' | 0
        'Asia/Almaty'     | '2024-02-29T18:00:00Z' | '+05:00' | '+05:00' | 0
    }

    def 'STANDARD onsets from recurring rules and explicit dates are applied in chronological order'() {
        given:
        def calendar = new CalendarBuilder().build(new StringReader('''BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//ical4j//test//EN
BEGIN:VTIMEZONE
TZID:Test/Interleaved
BEGIN:STANDARD
DTSTART:20000101T030000
TZOFFSETFROM:+0200
TZOFFSETTO:+0100
RRULE:FREQ=YEARLY;UNTIL=20020101T010000Z
RDATE:20991001T030000
END:STANDARD
BEGIN:STANDARD
DTSTART:20010601T030000
TZOFFSETFROM:+0200
TZOFFSETTO:+0200
RDATE:20990601T020000
END:STANDARD
BEGIN:DAYLIGHT
DTSTART:20000301T020000
TZOFFSETFROM:+0100
TZOFFSETTO:+0200
RRULE:FREQ=YEARLY;UNTIL=20030301T010000Z
END:DAYLIGHT
END:VTIMEZONE
END:VCALENDAR'''))
        def rules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()

        expect:
        rules.getStandardOffset(Instant.parse('2001-08-01T00:00:00Z')) == ZoneOffset.ofHours(2)
        rules.getStandardOffset(Instant.parse('2002-01-01T01:00:00Z')) == ZoneOffset.ofHours(1)
        rules.isDaylightSavings(Instant.parse('2099-05-31T23:59:59Z'))
        !rules.isDaylightSavings(Instant.parse('2099-06-01T00:00:00Z'))
        rules.getOffset(Instant.parse('2099-06-01T00:00:00Z')) == ZoneOffset.ofHours(2)

        and: 'a future RDATE outside the wall transition history cannot introduce daylight saving on its own'
        def october = Instant.parse('2099-10-01T01:00:00Z')
        rules.getOffset(october) == ZoneOffset.ofHours(2)
        rules.getStandardOffset(october) == ZoneOffset.ofHours(2)
        !rules.isDaylightSavings(october)
    }

    def 'build DST transitions from non-recurring (single date-time) observances'() {
        given: 'a VTIMEZONE whose DAYLIGHT/STANDARD observances are one-off transitions (no RRULE)'
        // This is the form emitted by some clients (e.g. Apple/iCloud) - see issue #793.
        def tzstring = '''\
                BEGIN:VCALENDAR
                VERSION:2.0
                BEGIN:VTIMEZONE
                TZID:America/New_York
                X-LIC-LOCATION:America/New_York
                BEGIN:DAYLIGHT
                DTSTART;VALUE=DATE-TIME:20250309T070000
                TZNAME:EDT
                TZOFFSETFROM:-0500
                TZOFFSETTO:-0400
                END:DAYLIGHT
                BEGIN:STANDARD
                DTSTART;VALUE=DATE-TIME:20251102T060000
                TZNAME:EST
                TZOFFSETFROM:-0400
                TZOFFSETTO:-0500
                END:STANDARD
                END:VTIMEZONE
                END:VCALENDAR
                '''.stripIndent()
        def vtimezone = new CalendarBuilder().build(new StringReader(tzstring)).getComponent('VTIMEZONE').get()

        when: 'zone rules are built from the VTIMEZONE'
        def zonerules = new ZoneRulesBuilder().vTimeZone(vtimezone).build()

        then: 'the one-off DST transitions are applied rather than collapsing to a single fixed offset'
        // before the fix these observances produced no transitions, so summer incorrectly returned EST (-05:00)
        zonerules.getOffset(LocalDateTime.of(2025, 2, 21, 14, 30)) == ZoneOffset.ofHours(-5)
        zonerules.getOffset(LocalDateTime.of(2025, 7, 15, 14, 30)) == ZoneOffset.ofHours(-4)
    }

    def 'parse non-DST VTIMEZONE with BYMONTH-only rule (Apple Asia/Tokyo)'() {
        given: 'a calendar with an Apple-style non-DST Asia/Tokyo VTIMEZONE and an event'
        def cal = '''BEGIN:VCALENDAR
VERSION:2.0
CALSCALE:GREGORIAN
BEGIN:VTIMEZONE
TZID:Asia/Tokyo
BEGIN:STANDARD
DTSTART:20000101T000000
RRULE:FREQ=YEARLY;BYMONTH=1
TZNAME:JST
TZOFFSETFROM:+0900
TZOFFSETTO:+0900
END:STANDARD
END:VTIMEZONE
BEGIN:VEVENT
UID:325B6458-1654-4318-9050-F0BEF24518B6
DTSTART;TZID=Asia/Tokyo;VALUE=DATE-TIME:20260413T130000
DTEND;TZID=Asia/Tokyo;VALUE=DATE-TIME:20260413T133000
DTSTAMP;VALUE=DATE-TIME:20260530T140853Z
RRULE:FREQ=WEEKLY;INTERVAL=1;WKST=MO;BYDAY=MO;UNTIL=20990331T040000Z
END:VEVENT
END:VCALENDAR'''

        when: 'the calendar is parsed'
        def calendar = new CalendarBuilder().build(new StringReader(cal))

        then: 'no exception is thrown'
        noExceptionThrown()

        when: 'zone rules are built from the embedded VTIMEZONE'
        def vtimezone = calendar.getComponent('VTIMEZONE').get()
        def zonerules = new ZoneRulesBuilder().vTimeZone(vtimezone).build()

        then: 'the zone resolves to a fixed +09:00 offset'
        zonerules.getOffset(LocalDateTime.of(2026, 4, 13, 13, 0)) == ZoneOffset.ofHours(9)

        and: 'no transition rule is generated for the no-effect (from == to) observance'
        zonerules.getTransitionRules().isEmpty()
    }

    def 'BYMONTH-only observance yields a fixed-date transition rule derived from DTSTART'() {
        given: 'an alternating zone whose STANDARD return uses a BYMONTH-only (fixed-date) rule'
        def cal = '''BEGIN:VCALENDAR
BEGIN:VTIMEZONE
TZID:Test/FixedReturn
BEGIN:DAYLIGHT
DTSTART:20000326T020000
RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=-1SU
TZOFFSETFROM:+0100
TZOFFSETTO:+0200
END:DAYLIGHT
BEGIN:STANDARD
DTSTART:20001015T030000
RRULE:FREQ=YEARLY;BYMONTH=10
TZOFFSETFROM:+0200
TZOFFSETTO:+0100
END:STANDARD
END:VTIMEZONE
END:VCALENDAR'''

        when: 'zone rules are built'
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()
        def rules = zonerules.getTransitionRules()

        then: 'the October (BYMONTH-only) rule uses the DTSTART day-of-month with no weekday constraint'
        def october = rules.find { it.month == java.time.Month.OCTOBER }
        october != null
        october.dayOfMonthIndicator == 15
        october.dayOfWeek == null

        and: 'the March rule (BYDAY=-1SU) is unchanged and keeps its weekday constraint'
        def march = rules.find { it.month == java.time.Month.MARCH }
        march != null
        march.dayOfWeek == DayOfWeek.SUNDAY
    }

    def 'test relaxed parsing of invalid tz definitions'() {

        given: 'relaxed parsing enabled'
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)

        when: 'an invalid tz def is parsed'
        def tzstring = '''BEGIN:VCALENDAR
BEGIN:VTIMEZONE
TZID:US/Central
BEGIN:STANDARD
DTSTART:20070101T000000Z
RRULE:FREQ=YEARLY;WKST=SU;BYMONTH=11;BYDAY=1SU
TZOFFSETFROM:-0500
TZOFFSETTO:-0600
END:STANDARD
BEGIN:DAYLIGHT
DTSTART:20070101T000000Z
RRULE:FREQ=YEARLY;WKST=SU;BYMONTH=3;BYDAY=1SU
TZOFFSETFROM:-0600
TZOFFSETTO:-0500
END:DAYLIGHT
END:VTIMEZONE
END:VCALENDAR'''

        def cal = new CalendarBuilder().build(new StringReader(tzstring))
        def vtimezone = cal.getComponent('VTIMEZONE').get()

        then:
        noExceptionThrown()
    }

    @Unroll
    def 'BYDAY ordinal transition rule matches the JDK tzdb: #tzId #month #year'() {
        given: 'zone rules derived from the bundled VTIMEZONE'
        def zonerules = new ZoneRulesBuilder()
                .vTimeZone(timeZoneRegistry.getTimeZone(tzId).getVTimeZone()).build()

        and: 'the transition the JDK tzdb reports for the same zone, month and year'
        def zoneId = ZoneId.of(tzId)
        def searchFrom = LocalDate.of(year, month, 1).atStartOfDay(zoneId).toInstant()
        def expected = zoneId.rules.nextTransition(searchFrom).dateTimeBefore.toLocalDate()

        expect: 'a rule exists for that month'
        def rule = zonerules.transitionRules.find { it.month == month }
        rule != null

        and: 'projecting it onto the year yields the same date as the JDK'
        rule.createTransition(year).dateTimeBefore.toLocalDate() == expected

        where:
        tzId                  | month              | year
        // BYDAY=2SU - a positive ordinal greater than one. See issue #902: the ordinal was
        // passed to ZoneOffsetTransitionRule as a day-of-month, so "second Sunday" was read as
        // "first Sunday on or after the 2nd" and DST started up to a week early. The result was
        // only correct in years where 1 March happens to be a Sunday, such as 2026.
        'America/New_York'    | java.time.Month.MARCH        | 2025
        'America/New_York'    | java.time.Month.MARCH        | 2026
        'America/New_York'    | java.time.Month.MARCH        | 2027
        'America/Chicago'     | java.time.Month.MARCH        | 2025
        'America/Chicago'     | java.time.Month.MARCH        | 2027
        'America/Los_Angeles' | java.time.Month.MARCH        | 2028
        // BYDAY=1SU - a positive ordinal of one, which mapped correctly before the fix too
        'America/New_York'    | java.time.Month.NOVEMBER     | 2025
        'America/New_York'    | java.time.Month.NOVEMBER     | 2026
        // BYDAY=-1SU - a negative ordinal, counted back from the end of the month
        'Europe/Paris'        | java.time.Month.MARCH        | 2025
        'Europe/Paris'        | java.time.Month.MARCH        | 2026
        'Europe/Paris'        | java.time.Month.OCTOBER      | 2025
        'Europe/Paris'        | java.time.Month.OCTOBER      | 2027
        'Europe/London'       | java.time.Month.OCTOBER      | 2026
    }

    @Unroll
    def 'BYDAY ordinal #byDay maps to day-of-month indicator #expectedIndicator'() {
        given: 'a VTIMEZONE whose DAYLIGHT observance uses the given BYDAY ordinal'
        def cal = """BEGIN:VCALENDAR
BEGIN:VTIMEZONE
TZID:Test/Ordinal
BEGIN:DAYLIGHT
DTSTART:20000312T020000
RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=$byDay
TZOFFSETFROM:-0500
TZOFFSETTO:-0400
END:DAYLIGHT
BEGIN:STANDARD
DTSTART:20001105T020000
RRULE:FREQ=YEARLY;BYMONTH=11;BYDAY=1SU
TZOFFSETFROM:-0400
TZOFFSETTO:-0500
END:STANDARD
END:VTIMEZONE
END:VCALENDAR"""

        when: 'zone rules are built'
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()
        def march = zonerules.transitionRules.find { it.month == java.time.Month.MARCH }

        then: 'the RFC5545 ordinal is translated to the java.time indicator, keeping the weekday'
        march.dayOfMonthIndicator == expectedIndicator
        march.dayOfWeek == DayOfWeek.SUNDAY

        where:
        byDay   | expectedIndicator
        '1SU'   | 1
        '2SU'   | 8
        '3SU'   | 15
        '4SU'   | 22
        '-1SU'  | -1
        '-2SU'  | -8
        '-3SU'  | -15
        '-4SU'  | -22
        // beyond the fourth week from the end the indicator would leave the -28..31 range that
        // ZoneOffsetTransitionRule accepts, so it is clamped instead of throwing
        '-5SU'  | -28
        // 29 would not exist in a 28-day February, so the positive side is clamped too
        '5SU'   | 28
    }

    @Unroll
    def 'BYDAY ordinal #byDay in February builds a rule that works in #year'() {
        given: 'a VTIMEZONE whose DAYLIGHT observance falls in February'
        def cal = """BEGIN:VCALENDAR
BEGIN:VTIMEZONE
TZID:Test/February
BEGIN:DAYLIGHT
DTSTART:20000213T020000
RRULE:FREQ=YEARLY;BYMONTH=2;BYDAY=$byDay
TZOFFSETFROM:-0500
TZOFFSETTO:-0400
END:DAYLIGHT
BEGIN:STANDARD
DTSTART:20001105T020000
RRULE:FREQ=YEARLY;BYMONTH=11;BYDAY=1SU
TZOFFSETFROM:-0400
TZOFFSETTO:-0500
END:STANDARD
END:VTIMEZONE
END:VCALENDAR"""

        when: 'zone rules are built and the February rule is projected onto the year'
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()
        def february = zonerules.transitionRules.find { it.month == java.time.Month.FEBRUARY }
        def date = february.createTransition(year).dateTimeBefore.toLocalDate()

        then: 'the transition lands on the expected Sunday instead of throwing'
        date == expected

        where:
        byDay | year | expected
        '2SU' | 2025 | LocalDate.of(2025, 2, 9)
        '2SU' | 2024 | LocalDate.of(2024, 2, 11)
        '4SU' | 2026 | LocalDate.of(2026, 2, 22)
        // 2026 has no fifth Sunday in February and no 29th; the clamp picks the first
        // Sunday on or after the 28th
        '5SU' | 2026 | LocalDate.of(2026, 3, 1)
        '5SU' | 2021 | LocalDate.of(2021, 2, 28)
        // leap-year February 2032 has five Sundays, so the clamp selects the fifth exactly
        '5SU' | 2032 | LocalDate.of(2032, 2, 29)
        // in a 28-day February -28 anchors on the 1st; with no fifth-from-last Sunday it takes the
        // last Sunday on or before the 1st, which is in January when the 1st is not a Sunday
        '-5SU' | 2027 | LocalDate.of(2027, 1, 31)
        '-5SU' | 2026 | LocalDate.of(2026, 2, 1)
        // in 2032 the fifth-from-last Sunday exists and is selected exactly
        '-5SU' | 2032 | LocalDate.of(2032, 2, 1)
    }

    def 'BYDAY without an ordinal falls back to BYMONTHDAY or DTSTART'() {
        given: 'a VTIMEZONE using a plain weekday (no ordinal) in BYDAY'
        def cal = """BEGIN:VCALENDAR
BEGIN:VTIMEZONE
TZID:Test/NoOrdinal
BEGIN:DAYLIGHT
DTSTART:20000312T020000
RRULE:FREQ=YEARLY;BYMONTH=3;BYDAY=SU$byMonthDay
TZOFFSETFROM:-0500
TZOFFSETTO:-0400
END:DAYLIGHT
BEGIN:STANDARD
DTSTART:20001105T020000
RRULE:FREQ=YEARLY;BYMONTH=11;BYDAY=1SU
TZOFFSETFROM:-0400
TZOFFSETTO:-0500
END:STANDARD
END:VTIMEZONE
END:VCALENDAR"""

        when: 'zone rules are built'
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()
        def march = zonerules.transitionRules.find { it.month == java.time.Month.MARCH }

        then: 'the ordinal-free weekday is not run through the ordinal mapping'
        march.dayOfMonthIndicator == expectedIndicator
        march.dayOfWeek == DayOfWeek.SUNDAY

        where:
        byMonthDay          | expectedIndicator
        ''                  | 12      // no BYMONTHDAY - falls back to the DTSTART day
        ';BYMONTHDAY=8,9,10,11,12,13,14' | 8
    }

    @Unroll
    @Timeout(20)
    def 'observance recurrence expansion is bounded for a sub-yearly frequency: #freq'() {
        given: 'a VTIMEZONE whose observance recurs far more often than yearly, from an early DTSTART'
        def cal = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//ical4j//test//EN
BEGIN:VTIMEZONE
TZID:Test/Bomb
BEGIN:STANDARD
DTSTART:19700101T000000
RRULE:FREQ=$freq
TZOFFSETFROM:+0000
TZOFFSETTO:+0100
END:STANDARD
END:VTIMEZONE
END:VCALENDAR"""

        when: 'the calendar is parsed and zone rules are built'
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()

        then: 'the historical transitions are capped instead of one per interval across decades'
        zonerules.transitions.size() <= 1000

        where:
        freq << ['HOURLY', 'MINUTELY', 'SECONDLY']
    }

    def 'day #dayOfMonth in #month with day-of-week #dayOfWeek resolves to indicator #expected'() {
        expect:
        ZoneRulesBuilder.transitionDayIndicator(month, dayOfMonth, dayOfWeek) == expected

        where:
        month                    | dayOfMonth | dayOfWeek        | expected
        java.time.Month.MARCH    | 12         | null             | 12
        java.time.Month.FEBRUARY | 28         | null             | 28
        java.time.Month.FEBRUARY | 29         | null             | null    // only in leap years
        java.time.Month.FEBRUARY | 30         | null             | null
        java.time.Month.JUNE     | 31         | null             | null
        java.time.Month.JUNE     | 30         | null             | 30
        java.time.Month.MARCH    | -1         | null             | -1
        java.time.Month.MARCH    | -30        | null             | 2
        java.time.Month.JUNE     | -31        | null             | null
        java.time.Month.FEBRUARY | -29        | null             | null
        java.time.Month.FEBRUARY | 0          | null             | null
        java.time.Month.FEBRUARY | 30         | DayOfWeek.SUNDAY | -1
        java.time.Month.JUNE     | 31         | DayOfWeek.SUNDAY | -1
        java.time.Month.MARCH    | 30         | DayOfWeek.SUNDAY | 30    // exists every year: the first Sunday on or after it
        java.time.Month.MARCH    | 12         | DayOfWeek.SUNDAY | 12
        java.time.Month.MARCH    | -30        | DayOfWeek.SUNDAY | 2
        java.time.Month.FEBRUARY | -29        | DayOfWeek.SUNDAY | 1
    }

    def 'an observance RRULE on a day its month lacks builds rules that answer future instants: #rrule'() {
        given:
        def cal = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//ical4j//test//EN
BEGIN:VTIMEZONE
TZID:X-Fuzz/2
BEGIN:STANDARD
DTSTART:$dtstart
TZOFFSETFROM:+0000
TZOFFSETTO:+0100
RRULE:$rrule
END:STANDARD
END:VTIMEZONE
END:VCALENDAR"""

        when:
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()

        then: 'every future year resolves, and the offset after any transition is TZOFFSETTO'
        (2027..2040).every { year ->
            zonerules.getOffset(Instant.parse("${year}-12-01T00:00:00Z")) == ZoneOffset.ofHours(1)
        }

        where:
        dtstart           | rrule
        '20250101T020000' | 'FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=30'
        '20250101T020000' | 'FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=29'
        '20250131T020000' | 'FREQ=YEARLY;BYMONTH=6'
        '20250101T020000' | 'FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=30;BYDAY=SU'
    }

    def 'an observance RRULE with BYDAY=0SU builds rules under relaxed parsing and is rejected strictly'() {
        given: 'a VTIMEZONE whose observance rule has a zero BYDAY offset'
        def cal = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//ical4j//test//EN
BEGIN:VTIMEZONE
TZID:X-Fuzz/2
BEGIN:STANDARD
DTSTART:19960331T020000
TZOFFSETFROM:+0000
TZOFFSETTO:+0100
RRULE:FREQ=YEARLY;BYMONTH=6;BYDAY=0SU
END:STANDARD
END:VTIMEZONE
END:VCALENDAR"""

        when: 'the calendar is parsed strictly'
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, false)
        new CalendarBuilder().build(new StringReader(cal))

        then: 'the out-of-range offset is rejected'
        thrown(ParserException)

        when: 'the calendar is parsed with relaxed parsing'
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)
        def calendar = new CalendarBuilder().build(new StringReader(cal))
        def zonerules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()

        then: 'zero is read as the plain weekday and future years resolve'
        (2027..2040).every { year ->
            zonerules.getOffset(Instant.parse("${year}-12-01T00:00:00Z")) == ZoneOffset.ofHours(1)
        }

        cleanup:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, false)
    }

    @Timeout(10)
    def 'GHSA-c99g-vrrf-q66c: sparse observance RRULEs do not dominate parsing'() {
        given: 'a VTIMEZONE whose observances repeat a sparse sub-daily RRULE'
        def rrules = 'RRULE:FREQ=SECONDLY;INTERVAL=4;BYMINUTE=0;BYSECOND=0\r\n' * 50
        def ics = """BEGIN:VCALENDAR\r
VERSION:2.0\r
PRODID:-//test//EN\r
BEGIN:VTIMEZONE\r
TZID:Sparse\r
BEGIN:STANDARD\r
DTSTART:19700101T000000\r
TZOFFSETFROM:+0100\r
TZOFFSETTO:+0000\r
${rrules}END:STANDARD\r
BEGIN:STANDARD\r
DTSTART:19700101T000000\r
TZOFFSETFROM:+0000\r
TZOFFSETTO:+0100\r
${rrules}END:STANDARD\r
END:VTIMEZONE\r
END:VCALENDAR\r
"""

        when: 'the calendar is parsed, which registers the timezone and builds its rules'
        def calendar = new CalendarBuilder().build(new StringReader(ics))

        then: 'the rules are built from the initial onsets'
        def rules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()
        rules.transitions.size() <= 2
    }

    @Timeout(30)
    def 'GHSA-c99g-vrrf-q66c: historical transitions are capped for a VTIMEZONE with many observances'() {
        given: 'a VTIMEZONE with many monthly observances'
        def observances = (0..<30).collect { i ->
            def (from, to) = i % 2 == 0 ? ['+0100', '+0000'] : ['+0000', '+0100']
            "BEGIN:STANDARD\r\nDTSTART:19500101T000000\r\nTZOFFSETFROM:${from}\r\nTZOFFSETTO:${to}\r\n" +
                    "RRULE:FREQ=MONTHLY;BYMONTHDAY=${i + 1}\r\nEND:STANDARD\r\n"
        }.join()
        def calendar = new CalendarBuilder().build(new StringReader(
                "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//test//EN\r\nBEGIN:VTIMEZONE\r\nTZID:Many\r\n" +
                        "${observances}END:VTIMEZONE\r\nEND:VCALENDAR\r\n"))

        when: 'zone rules are built'
        def rules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()

        then: 'the transitions stop at the limit rather than covering all 30 observances'
        !rules.transitions.isEmpty()
        rules.transitions.size() <= ZoneRulesBuilder.MAX_TRANSITION_ONSETS +
                net.fortuna.ical4j.model.component.Observance.MAX_RECURRENCE_ONSETS
    }

    def 'the first of two standard offsets with an onset at the same instant applies'() {
        given: 'two observances that both start at the start of 2000'
        def observances = ['+0100', '+0200'].collect {
            "BEGIN:STANDARD\r\nDTSTART:20000101T000000\r\nTZOFFSETFROM:+0000\r\nTZOFFSETTO:${it}\r\nEND:STANDARD\r\n"
        }.join()
        def calendar = new CalendarBuilder().build(new StringReader(
                "BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//test//EN\r\nBEGIN:VTIMEZONE\r\nTZID:Same\r\n" +
                        "${observances}END:VTIMEZONE\r\nEND:VCALENDAR\r\n"))

        when: 'zone rules are built'
        def rules = new ZoneRulesBuilder().vTimeZone(calendar.getComponent('VTIMEZONE').get()).build()

        then: 'the wall offset and the standard offset are both those of the first observance'
        def instant = Instant.parse('2000-06-01T00:00:00Z')
        rules.transitions.size() == 1
        rules.getOffset(instant) == ZoneOffset.ofHours(1)
        rules.getStandardOffset(instant) == ZoneOffset.ofHours(1)
    }
}
