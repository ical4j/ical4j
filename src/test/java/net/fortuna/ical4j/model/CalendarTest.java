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
package net.fortuna.ical4j.model;

import net.fortuna.ical4j.data.CalendarBuilder;
import net.fortuna.ical4j.model.component.CalendarComponent;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.parameter.TzId;
import net.fortuna.ical4j.model.parameter.Value;
import net.fortuna.ical4j.model.property.RRule;
import net.fortuna.ical4j.model.property.Uid;
import net.fortuna.ical4j.transform.recurrence.Frequency;
import net.fortuna.ical4j.util.CompatibilityHints;
import net.fortuna.ical4j.validate.ValidationEntry;
import net.fortuna.ical4j.validate.ValidationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.StringReader;
import java.net.URISyntaxException;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoField;

import static net.fortuna.ical4j.model.WeekDay.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Created on 16/03/2005
 *
 * $Id$
 *
 * @author Ben
 *
 *         A test case for creating calendars.
 */
public class CalendarTest {

    private Calendar calendar;

    @BeforeEach
    public void setUp() {
        calendar = new Calendar().withDefaults()
                .withProdId("-//Ben Fortuna//iCal4j 1.0//EN")
                .withComponent(new VEvent().add(new Uid("1")))
                .getFluentTarget();
    }

    @Test
    public void testValid() throws ValidationException {
        
        calendar.validate();
    }

    private static Calendar recurringEvent(String originalStart, String newStart, String recurrenceId) throws Exception {
        String event = "BEGIN:VEVENT\r\nUID:meeting\r\nDTSTAMP:20160501T010000Z\r\n";
        String master = originalStart.isEmpty() ? "" : event + "DTSTART" + originalStart
                + "\r\nRRULE:FREQ=WEEKLY;COUNT=3\r\nEND:VEVENT\r\n";
        // The exception may precede the original event in the calendar.
        return new CalendarBuilder().build(new StringReader("BEGIN:VCALENDAR\r\nVERSION:2.0\r\nPRODID:-//Example//EN\r\n"
                + event + "DTSTART" + newStart + "\r\nRECURRENCE-ID" + recurrenceId + "\r\nEND:VEVENT\r\n"
                + master + "END:VCALENDAR\r\n"));
    }

    @ParameterizedTest
    @CsvSource({
            ";TZID=US/Eastern:20160531T200000, :20160608T000000",
            ":20160601T000000Z, :20160608T000000",
            ":20160601T000000, :20160608T000000Z",
            ";VALUE=DATE:20160601, :20160608T000000",
            ":20160601T000000, ;VALUE=DATE:20160608"
    })
    void recurrenceIdMustMatchOriginalStart(String originalStart, String recurrenceId) throws Exception {
        Calendar series = recurringEvent(originalStart, recurrenceId, recurrenceId);
        assertFalse(series.validate(false).hasErrors());
        var result = series.validate();
        assertTrue(result.getEntries().stream().anyMatch(entry -> entry.getSeverity() == ValidationEntry.Severity.ERROR
                && entry.getMessage().contains("RECURRENCE-ID") && entry.getMessage().contains("DTSTART")));
    }

    @ParameterizedTest
    @CsvSource({
            ";TZID=US/Eastern:20160531T200000, :20160608T000000Z",
            ":20160601T000000Z, ;TZID=US/Eastern:20160607T200000",
            ":20160601T000000, :20160608T000000",
            ";VALUE=DATE:20160601, ;VALUE=DATE:20160608"
    })
    void recurrenceIdCanDifferFromRescheduledStart(String originalStart, String recurrenceId) throws Exception {
        Calendar series = recurringEvent(originalStart, ":20160609T130000", recurrenceId);
        assertTrue(series.validate().getEntries().isEmpty());
    }

    @Test
    void unrelatedEventCannotSupplyOriginalStart() throws Exception {
        Calendar series = recurringEvent(":20160601T000000Z", ":20160609T130000", ":20160608T000000Z");
        VEvent other = new VEvent(LocalDateTime.of(2016, 6, 1, 0, 0), "Other event").add(new Uid("other"));
        series.add(other);
        assertTrue(series.validate().getEntries().isEmpty());
    }

    @Test
    void ambiguousOriginalStartDoesNotRejectException() throws Exception {
        Calendar series = recurringEvent(":20160601T000000Z", ":20160609T130000Z", ":20160608T000000Z");
        VEvent revision = new VEvent(LocalDateTime.of(2016, 6, 1, 0, 0), "Another revision").add(new Uid("meeting"));
        series.add(revision);
        assertFalse(series.validate().hasErrors());
    }

    @Test
    void unresolvedZoneRemainsAPropertyError() throws Exception {
        Calendar series = recurringEvent(";TZID=Unknown:20160601T000000", ":20160609T130000Z", ":20160608T000000Z");
        var result = series.validate();
        assertTrue(result.getEntries().stream().anyMatch(entry -> entry.getMessage().contains("Unresolvable TZID")));
        assertFalse(result.getEntries().stream().anyMatch(entry -> entry.getMessage().contains("RECURRENCE-ID")));
    }

    @Test
    void detachedExceptionWarnsWithoutChangingDates() throws Exception {
        Calendar detached = recurringEvent("", ";TZID=US/Eastern:20160531T200000", ":20160608T000000");
        String before = detached.toString();
        var result = detached.validate();
        assertFalse(result.hasErrors());
        assertTrue(result.getEntries().stream().anyMatch(entry -> entry.getSeverity() == ValidationEntry.Severity.WARNING
                && entry.getMessage().contains("RECURRENCE-ID")));
        assertEquals(before, detached.toString());
    }

    @Test
    void relaxedValidationWarnsForMismatchedRecurrenceId() throws Exception {
        Calendar series = recurringEvent(":20160601T000000Z", ":20160609T130000Z", ":20160608T000000");
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION, true);
        try {
            var result = series.validate();
            assertFalse(result.hasErrors());
            assertTrue(result.getEntries().stream().anyMatch(entry -> entry.getSeverity() == ValidationEntry.Severity.WARNING
                    && entry.getMessage().contains("RECURRENCE-ID")));
        } finally {
            CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION);
        }
    }

    @Test
    public void testWithComponentFromFluentTarget() {
        CalendarComponent event = new VEvent().withProperty(new Uid("2")).getFluentTarget();

        Calendar result = new Calendar().withComponent(event).getFluentTarget();

        assertTrue(result.getComponent(Component.VEVENT).isPresent());
    }

    @Test
    public void testValid2() throws URISyntaxException, ConstraintViolationException {
        TzId tzParam = new TzId(TimeZoneRegistry.getGlobalZoneId("Australia/Melbourne").getId());

        // Add events, etc..
        Calendar copyCalendar = new Calendar(calendar);

        ZonedDateTime start = ZonedDateTime.now().with(ChronoField.DAY_OF_WEEK,
                DayOfWeek.MONDAY.getValue()).withHour(9).withMinute(0).withSecond(0);

        ZonedDateTime end = start.plusYears(1);

        VEvent week1UserA = new VEvent(start, java.time.Duration.ofHours(8), "Week 1 - User A");
        week1UserA.getRequiredProperty(Property.DTSTART).add(tzParam).add(Value.DATE);

        WeekDayList monToFri = new WeekDayList(MO, TU, WE, TH, FR);
        Recur<ZonedDateTime> week1UserARecur = new Recur.Builder<ZonedDateTime>().frequency(Frequency.WEEKLY)
                .until(end).interval(3).dayList(monToFri).hourList(9).build();
        week1UserA.add(new RRule<>(week1UserARecur)).add(new Uid("000001@modularity.net.au"));

        start = start.plusWeeks(1);
        end = end.plusWeeks(1);

        VEvent week2UserB = new VEvent(start, java.time.Duration.ofHours(8), "Week 2 - User B");
        week2UserB.getRequiredProperty(Property.DTSTART).add(tzParam).add(Value.DATE);

        Recur<ZonedDateTime> week2UserBRecur = new Recur.Builder<ZonedDateTime>().frequency(Frequency.WEEKLY)
                .until(end).interval(3).dayList(monToFri).hourList(9).build();
        week2UserB.add(new RRule<>(week2UserBRecur)).add(new Uid("000002@modularity.net.au"));

        start = start.plusWeeks(1);
        end = end.plusWeeks(1);

        VEvent week3UserC = new VEvent(start, java.time.Duration.ofHours(8), "Week 3 - User C");
        week3UserC.getRequiredProperty(Property.DTSTART).add(tzParam);

        Recur<ZonedDateTime> week3UserCRecur = new Recur.Builder<ZonedDateTime>().frequency(Frequency.WEEKLY)
                .until(end).interval(3).dayList(monToFri).hourList(9).build();
        week3UserC.add(new RRule<>(week3UserCRecur)).add(new Uid("000003@modularity.net.au"));

        copyCalendar.add(week1UserA).add(week2UserB).add(week3UserC);

        // test event date ranges..
        copyCalendar = new Calendar(calendar);

        start = ZonedDateTime.now().withYear(2006).withMonth(1).withDayOfMonth(1)
                .withHour(9).withMinute(0).withSecond(0);

        end = start.plusYears(1);

        week1UserA = new VEvent(start, java.time.Duration.ofHours(8), "Week 1 - User A");
        week1UserA.getRequiredProperty(Property.DTSTART).add(tzParam);

        week1UserARecur = new Recur.Builder<ZonedDateTime>().frequency(Frequency.WEEKLY)
                .until(end).interval(3).dayList(monToFri).hourList(9).build();
        week1UserA.add(new RRule<>(week1UserARecur)).add(new Uid("000001@modularity.net.au"));

        start = start.plusWeeks(1);
        end = end.plusWeeks(1);

        week2UserB = new VEvent(start, java.time.Duration.ofHours(8), "Week 2 - User B");
        week2UserB.getRequiredProperty(Property.DTSTART).add(tzParam);

        week2UserBRecur = new Recur.Builder<ZonedDateTime>().frequency(Frequency.WEEKLY)
                .until(end).interval(3).dayList(monToFri).hourList(9).build();
        week2UserB.add(new RRule<>(week2UserBRecur)).add(new Uid("000002@modularity.net.au"));

        start = start.plusWeeks(1);
        end = end.plusWeeks(1);

        week3UserC = new VEvent(start, java.time.Duration.ofHours(8), "Week 3 - User C");
        week3UserC.getRequiredProperty(Property.DTSTART).add(tzParam);

        week3UserCRecur = new Recur.Builder<ZonedDateTime>().frequency(Frequency.WEEKLY)
                .until(end).interval(3).dayList(monToFri).hourList(9).build();
        week3UserC.add(new RRule<>(week3UserCRecur)).add(new Uid("000003@modularity.net.au"));

        copyCalendar.add(week1UserA).add(week2UserB).add(week3UserC);
        copyCalendar.validate();

    }
}
