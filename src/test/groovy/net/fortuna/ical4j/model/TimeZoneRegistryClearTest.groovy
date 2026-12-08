/*
 *  Copyright (c) 2026, Ben Fortuna
 *  All rights reserved.
 *
 *  Redistribution and use in source and binary forms, with or without
 *  modification, are permitted provided that the following conditions
 *  are met:
 *
 *   o Redistributions of source code must retain the above copyright
 *  notice, this list of conditions and the following disclaimer.
 *
 *   o Redistributions in binary form must reproduce the above copyright
 *  notice, this list of conditions and the following disclaimer in the
 *  documentation and/or other materials provided with the distribution.
 *
 *   o Neither the name of Ben Fortuna nor the names of any other contributors
 *  may be used to endorse or promote products derived from this software
 *  without specific prior written permission.
 *
 *  THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
 *  "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
 *  LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
 *  A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR
 *  CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 *  EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 *  PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 *  PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 *  LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 *  NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 *  SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 */


package net.fortuna.ical4j.model

import net.fortuna.ical4j.data.CalendarBuilder
import net.fortuna.ical4j.model.component.Observance
import net.fortuna.ical4j.model.component.Standard
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.component.VTimeZone
import net.fortuna.ical4j.model.property.DtStart
import net.fortuna.ical4j.model.property.TzId
import net.fortuna.ical4j.model.property.TzOffsetFrom
import net.fortuna.ical4j.model.property.TzOffsetTo
import spock.lang.Specification

import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneOffset
import java.time.ZonedDateTime

class TimeZoneRegistryClearTest extends Specification {

    private static String vtimezone(String tzId, String offset) {
        ['BEGIN:VTIMEZONE', "TZID:$tzId", 'BEGIN:STANDARD', 'DTSTART:19700101T000000',
         "TZOFFSETFROM:$offset", "TZOFFSETTO:$offset", 'END:STANDARD', 'END:VTIMEZONE'].join('\r\n')
    }

    private static String calendar(List<String> content) {
        (['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//ical4j//test//EN'] + content
                + ['END:VCALENDAR', '']).join('\r\n')
    }

    private static String event(String tzId) {
        ['BEGIN:VEVENT', 'UID:1@example.com', "DTSTART;TZID=$tzId:20250601T120000", 'END:VEVENT'].join('\r\n')
    }

    private static ZoneRulesProviderImpl.ZoneIdPool pool() {
        ZoneRulesProviderImpl.getInstance().orElseThrow().getZoneIdPool()
    }

    /** Built directly, as parsing a definition would register it (and take a zone id) in a builder's registry. */
    private static TimeZone timezone(String tzId) {
        new TimeZone((VTimeZone) new VTimeZone(new PropertyList([new TzId(tzId)]),
                new ComponentList([(Observance) new Standard().withProperty(new DtStart<>('19700101T000000'))
                        .withProperty(new TzOffsetFrom('+0100')).withProperty(new TzOffsetTo('+0100'))
                        .getFluentTarget()])))
    }

    def 'clear removes the zone rules of a registered definition'() {
        given: 'a registry holding a definition'
        def registry = TimeZoneRegistryFactory.instance.createRegistry()
        registry.register(new TimeZone(new CalendarBuilder().build(new StringReader(
                calendar([vtimezone('X-Cleared', '+1400')]))).getComponent(Component.VTIMEZONE).get()))
        assert registry.getZoneId('X-Cleared').rules.getOffset(Instant.now()) == ZoneOffset.ofHours(14)

        when: 'the registry is cleared'
        registry.clear()

        then: 'the definition, its zone id and its zone rules are all gone'
        registry.getTimeZone('X-Cleared') == null
        registry.getZoneRules().isEmpty()

        when:
        registry.getZoneId('X-Cleared')

        then:
        thrown(DateTimeException)
    }

    def 'a calendar parsed after clear does not use the cleared definition'() {
        given: 'a builder that parsed a calendar redefining a well known zone'
        def builder = new CalendarBuilder()
        builder.build(new StringReader(calendar([vtimezone('America/New_York', '+1400')])))

        when: 'the registry is cleared and another calendar referencing that TZID is parsed'
        builder.registry.clear()
        def parsed = builder.build(new StringReader(calendar([event('America/New_York')])))
        def start = ((VEvent) parsed.getComponent(Component.VEVENT).get())
                .getDateTimeStart().getDate() as ZonedDateTime

        then: 'the zone resolves to the platform definition, not the one that was cleared'
        start.offset == ZoneOffset.ofHours(-4)
    }

    def 'clear returns the zone ids a registry took to the shared pool'() {
        given: 'a registry holding three definitions'
        def registry = TimeZoneRegistryFactory.instance.createRegistry()
        (0..<3).each { registry.register(timezone("X-Pooled/$it")) }
        assert registry.getZoneRules().size() == 3
        def available = pool().availableZoneIds()

        when: 'the registry is cleared'
        registry.clear()

        then: 'its three zone ids are available again'
        pool().availableZoneIds() == available + 3
    }
}
