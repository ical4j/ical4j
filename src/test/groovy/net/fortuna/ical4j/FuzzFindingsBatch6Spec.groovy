/**
 * Copyright (c) 2026, Ben Fortuna
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  o Redistributions of source code must retain the above copyright
 * notice, this list of conditions and the following disclaimer.
 *
 *  o Redistributions in binary form must reproduce the above copyright
 * notice, this list of conditions and the following disclaimer in the
 * documentation and/or other materials provided with the distribution.
 *
 *  o Neither the name of Ben Fortuna nor the names of any other contributors
 * may be used to endorse or promote products derived from this software
 * without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 * "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 * LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 * A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package net.fortuna.ical4j

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.*
import net.fortuna.ical4j.model.component.VTimeZone
import spock.lang.Shared
import spock.lang.Specification

import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.zone.ZoneRules

/**
 * Regression tests for the sixth batch of findings from the contributed fuzz harnesses (VTIMEZONE and ZoneRules).
 */
class FuzzFindingsBatch6Spec extends Specification {

    @Shared
    TimeZoneRegistry registry = TimeZoneRegistryFactory.instance.createRegistry()

    static VTimeZone vTimeZone(String observances) {
        def ics = """BEGIN:VCALENDAR
VERSION:2.0
PRODID:-//test//EN
BEGIN:VTIMEZONE
TZID:X-Test
${observances.trim()}
END:VTIMEZONE
END:VCALENDAR
""".replace('\n', '\r\n')
        new CalendarBuilder().build(new StringReader(ics)).<VTimeZone>getComponent(Component.VTIMEZONE).get()
    }

    ZoneRules bundledRules(String id) {
        new ZoneRulesBuilder().vTimeZone(registry.getTimeZone(id).vTimeZone).build()
    }

    // zonerulesbuilder-initial-offset-before-first-transition
    def 'before the first transition the offsets are those it changes from, as in the JDK'() {
        given:
        def rules = bundledRules(id)
        def jdk = ZoneId.of(id).rules
        def instant = Instant.parse(at)

        expect:
        rules.getOffset(instant) == ZoneOffset.of(offset)
        rules.getOffset(instant) == jdk.getOffset(instant)
        rules.getStandardOffset(instant) == jdk.getStandardOffset(instant)
        !rules.isDaylightSavings(instant)

        where:
        id                 | at                     | offset
        'Europe/Paris'     | '1900-01-01T00:00:00Z' | '+00:09:21'
        'Asia/Tokyo'       | '1887-12-31T14:00:00Z' | '+09:18:59'
        'America/New_York' | '1850-06-01T00:00:00Z' | '-04:56:02'
    }

    def 'the first transition changes both the wall and the standard offset'() {
        given:
        def rules = bundledRules('Asia/Tokyo')
        def onset = Instant.parse('1887-12-31T15:00:00Z')

        expect:
        rules.getOffset(onset) == ZoneOffset.ofHours(9)
        rules.getStandardOffset(onset) == ZoneOffset.ofHours(9)
        rules.getStandardOffset(onset.minusSeconds(1)) == ZoneOffset.ofHoursMinutesSeconds(9, 18, 59)
    }

    // vtimezone-getapplicableobservance-returns-observance-not-yet-in-force
    def 'no observance applies before every onset'() {
        given:
        def tokyo = registry.getTimeZone('Asia/Tokyo').vTimeZone
        def generated = vTimeZone('''
BEGIN:STANDARD
DTSTART:19600101T020000
TZOFFSETFROM:+0200
TZOFFSETTO:+0100
END:STANDARD
BEGIN:STANDARD
DTSTART:19500101T020000
TZOFFSETFROM:+0000
TZOFFSETTO:+0200
END:STANDARD
''')

        expect:
        tokyo.getApplicableObservance(Instant.parse('1800-01-01T00:00:00Z')) == null
        tokyo.getApplicableObservance(Instant.parse('1887-12-31T14:59:59Z')) == null
        tokyo.getApplicableObservance(Instant.parse('1887-12-31T15:00:00Z'))
                .getRequiredProperty(Property.DTSTART).value == '18880101T001859'
        generated.getApplicableObservance(Instant.parse('1900-01-01T00:00:00Z')) == null
        generated.getApplicableObservance(Instant.parse('1955-01-01T00:00:00Z'))
                .getRequiredProperty(Property.DTSTART).value == '19500101T020000'
    }

    def 'an observance applies from its onset instant'() {
        given:
        def vtz = registry.getTimeZone(id).vTimeZone
        def onset = Instant.parse(at)

        expect:
        vtz.getApplicableObservance(onset.minusSeconds(1)).getRequiredProperty(Property.TZOFFSETTO).offset ==
                ZoneOffset.of(before)
        vtz.getApplicableObservance(onset).getRequiredProperty(Property.TZOFFSETTO).offset == ZoneOffset.of(after)

        where:
        id                 | at                     | before      | after
        'Europe/Paris'     | '2026-03-29T01:00:00Z' | '+01:00'    | '+02:00'
        'Europe/Paris'     | '2026-10-25T01:00:00Z' | '+02:00'    | '+01:00'
        'America/New_York' | '2026-03-08T07:00:00Z' | '-05:00'    | '-04:00'
        'America/New_York' | '2026-11-01T06:00:00Z' | '-04:00'    | '-05:00'
        'Australia/Sydney' | '2026-10-03T16:00:00Z' | '+10:00'    | '+11:00'
        'Australia/Sydney' | '2026-04-04T16:00:00Z' | '+11:00'    | '+10:00'
    }

    def 'a VTIMEZONE whose observances all start in the future still builds zone rules'() {
        given:
        def vtz = vTimeZone('''
BEGIN:STANDARD
DTSTART:20990101T000000
TZOFFSETFROM:+0300
TZOFFSETTO:+0200
END:STANDARD
''')

        when:
        def rules = new ZoneRulesBuilder().vTimeZone(vtz).build()

        then:
        rules.getOffset(Instant.parse('2026-01-01T00:00:00Z')) == ZoneOffset.ofHours(3)
        rules.getOffset(Instant.parse('2100-01-01T00:00:00Z')) == ZoneOffset.ofHours(2)
    }

    // zonerulesbuilder-lone-transition-rule-wrong-future-offset
    def 'a lone recurring observance keeps its offset between its yearly onsets'() {
        given:
        def rules = new ZoneRulesBuilder().vTimeZone(vTimeZone('''
BEGIN:STANDARD
DTSTART:20250101T020000
TZOFFSETFROM:+0000
TZOFFSETTO:+0100
RRULE:FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=30
END:STANDARD
''')).build()

        expect:
        rules.getOffset(Instant.parse(at)) == ZoneOffset.ofHours(1)

        where:
        at << ['2028-01-01T08:38:24Z', '2030-01-10T00:00:00Z', '2030-06-01T00:00:00Z']
    }

    def 'a recurring observance whose counterpart no longer recurs keeps the offset it changes to'() {
        given:
        def rules = new ZoneRulesBuilder().vTimeZone(vTimeZone('''
BEGIN:STANDARD
DTSTART:20080406T020000
TZOFFSETFROM:+1100
TZOFFSETTO:+1030
RRULE:FREQ=YEARLY;BYMONTH=4;BYDAY=1SU
END:STANDARD
BEGIN:DAYLIGHT
DTSTART:20081005T020000
TZOFFSETFROM:+1030
TZOFFSETTO:+1100
END:DAYLIGHT
''')).build()

        expect:
        rules.getOffset(Instant.parse('2028-01-01T08:38:24Z')) == ZoneOffset.ofHoursMinutes(10, 30)
    }

    def 'a lone rule whose counterpart recurs without a month is still applied'() {
        // Cairo's STANDARD RRULE uses BYYEARDAY without BYMONTH, which a yearly transition rule cannot express
        given:
        def rules = bundledRules('Africa/Cairo')
        def jdk = ZoneId.of('Africa/Cairo').rules
        def summer = Instant.parse('2030-07-15T12:00:00Z')

        expect:
        rules.getOffset(summer) == ZoneOffset.ofHours(3)
        rules.getOffset(summer) == jdk.getOffset(summer)
    }

    def 'two rules that hand over to each other still give future transitions'() {
        given:
        def rules = bundledRules('Europe/Paris')

        expect:
        rules.transitionRules.size() == 2
        rules.getOffset(Instant.parse('2040-07-01T00:00:00Z')) == ZoneOffset.ofHours(2)
        rules.getOffset(Instant.parse('2040-01-01T00:00:00Z')) == ZoneOffset.ofHours(1)
    }
}
