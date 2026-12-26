/**
 * Copyright (c) 2012, Ben Fortuna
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
package net.fortuna.ical4j.model.property;

import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.model.*;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.parameter.TzId;
import net.fortuna.ical4j.model.parameter.Value;
import net.fortuna.ical4j.util.Strings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * $Id$
 * <p/>
 * Created on 10/12/2006
 * <p/>
 * Unit tests for {@link RDate}.
 *
 * @author Ben Fortuna
 */
public class RDateTest {

//    private static final Logger LOGLoggerLogFactoLoggergetLog(RDateTest.class);

    private ZoneId timezone;

    @BeforeEach
    public void setUp() throws Exception {
        timezone = TimeZoneRegistry.getGlobalZoneId("Australia/Melbourne");
    }

    @Test
    public void testSetTimeZone() {
        RDate<Instant> rDate = new RDate(new ArrayList<>());
        
        /*
        try {
            rDate.setTimeZone(timezone);
            fail("Should throw UnsupportedOperationException");
        }
        catch (UnsupportedOperationException uoe) {
            LOG.info("Caught exception: " + uoe.getMessage());
        }

        try {
            rDate.setTimeZone(null);
            fail("Should throw UnsupportedOperationException");
        }
        catch (UnsupportedOperationException uoe) {
            LOG.info("Caught exception: " + uoe.getMessage());
        }
        */

        rDate.add(new TzId(timezone.getId()));
        assertEquals(timezone.getId(), rDate.getParameter(Parameter.TZID).get().getValue());
    }

    @Test
    void periodRecurrencesUseTheCalendarTimeZone() throws Exception {
        // The VTIMEZONE can follow the event, so it is not yet known when the RDATE is parsed (#549).
        String value = "20220309T000000/20220309T120000,20220311T000000/20220311T120000";
        String input = "BEGIN:VCALENDAR\nVERSION:2.0\nPRODID:-//Test//EN\n" +
                "BEGIN:VEVENT\nUID:549\nDTSTAMP:20220301T000000Z\n" +
                "DTSTART;TZID=Test/Local:20220301T000000\n" +
                "RDATE;VALUE=PERIOD;TZID=Test/Local:" + value + "\nEND:VEVENT\n" +
                "BEGIN:VTIMEZONE\nTZID:Test/Local\nBEGIN:STANDARD\nDTSTART:19700101T000000\n" +
                "TZOFFSETFROM:+0100\nTZOFFSETTO:+0100\nEND:STANDARD\nEND:VTIMEZONE\nEND:VCALENDAR\n";

        Calendar calendar = new CalendarBuilder().build(new StringReader(input));
        VEvent event = calendar.<VEvent>getComponent(Component.VEVENT).orElseThrow();
        RDate<ZonedDateTime> rdate = event.<RDate<ZonedDateTime>>getProperty(Property.RDATE).orElseThrow();
        var periods = rdate.getPeriods().orElseThrow().iterator();

        Instant start = Instant.parse("2022-03-08T23:00:00Z");
        assertEquals(start, periods.next().getStart().toInstant());
        assertEquals(Instant.parse("2022-03-11T11:00:00Z"), periods.next().getEnd().toInstant());
        assertEquals(1, event.calculateRecurrenceSet(new Period<>(start, start.plusSeconds(60))).size());
        Instant end = Instant.parse("2022-03-09T11:00:00Z");
        assertTrue(event.calculateRecurrenceSet(new Period<>(end, end.plusSeconds(60))).isEmpty());
        assertEquals(value, rdate.getValue());
    }

    @Test
    void periodEndAndDurationDifferAcrossDaylightSaving() {
        ParameterList params = new ParameterList(List.of(Value.PERIOD, new TzId("Europe/Berlin")));
        RDate<ZonedDateTime> explicit = new RDate<>(params, "20220327T013000/20220327T033000");
        RDate<ZonedDateTime> duration = new RDate<>(params, "20220327T013000/PT2H");

        var first = explicit.getPeriods().orElseThrow().iterator().next();
        var second = duration.getPeriods().orElseThrow().iterator().next();
        assertEquals(Instant.parse("2022-03-27T00:30:00Z"), first.toInterval(ZoneId.of("UTC")).getStart());
        assertEquals(Instant.parse("2022-03-27T01:30:00Z"), first.toInterval(ZoneId.of("UTC")).getEnd());
        assertEquals(Instant.parse("2022-03-27T02:30:00Z"), second.toInterval(ZoneId.of("UTC")).getEnd());
        assertEquals("20220327T013000/PT2H", duration.getValue());

        // A nominal day still ends at noon even though only 23 hours have elapsed.
        RDate<ZonedDateTime> day = new RDate<>(params, "20220326T120000/P1D");
        var nominalDay = day.getPeriods().orElseThrow().iterator().next();
        assertEquals(java.time.Period.ofDays(1), nominalDay.getDuration());
        assertEquals(Instant.parse("2022-03-27T10:00:00Z"), nominalDay.toInterval().getEnd());
    }

    @Test
    void periodsWithoutTzIdStayFloatingOrUtc() {
        ParameterList params = new ParameterList(List.of(Value.PERIOD));
        RDate<LocalDateTime> floating = new RDate<>(params, "20220309T000000/PT1H");
        RDate<?> utc = new RDate<>(params, "20220309T000000Z/PT1H");
        assertEquals(LocalDateTime.parse("2022-03-09T00:00"),
                floating.getPeriods().orElseThrow().iterator().next().getStart());
        assertEquals(Instant.parse("2022-03-09T00:00:00Z"),
                Instant.from(utc.getPeriods().orElseThrow().iterator().next().getStart()));
    }

    @Test
    @Disabled
    public void testToString() throws Exception {
        RDate rDate = new RDate(new ParameterList(), "20121212T121212Z");
        assertEquals(Property.RDATE + ":20121212T121212Z" + Strings.LINE_SEPARATOR, rDate.toString());

        rDate = new RDate<>(new ParameterList(), DateList.parse("20121212T121212Z,20121213T121212Z"));
        assertEquals(Property.RDATE + ":20121212T121212Z,20121213T121212Z" + Strings.LINE_SEPARATOR, rDate.toString());

        rDate = new RDate();
        rDate.setValue("20121212T121212Z");
        assertEquals(Property.RDATE + ":20121212T121212Z" + Strings.LINE_SEPARATOR, rDate.toString());
    }

}
