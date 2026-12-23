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

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.threeten.extra.Interval;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.Temporal;
import java.util.TimeZone;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * $Id$
 *
 * <p>Period Tester.</p>
 *
 * </p>Tests the behaviour of the Period class to make sure it acts in
 * the expected way.</p>
 * @see net.fortuna.ical4j.model.Period
 */
public class PeriodTest {

    private static final Logger LOG = LoggerFactory.getLogger(PeriodTest.class);

    private TimeZone originalDefault;

    @BeforeEach
    void setUp() {
        originalDefault = java.util.TimeZone.getDefault();
    }

    @AfterEach
    void tearDown() {
        TimeZone.setDefault(originalDefault);
    }

    /**
     *
     */
    @Test
    public void testEquals() {
        Period period = null;
        Period expectedPeriod = null;
        assertEquals(expectedPeriod, period);
    }

    /**
     * Testing of timezone functionality.
     */
    @Test
    public void testTimezone() {
        // change default tz to non-UTC timezone.
        java.util.TimeZone originalTzDefault = java.util.TimeZone.getDefault();
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Australia/Melbourne"));

        ZonedDateTime start = ZonedDateTime.now().plusYears(1);
        ZonedDateTime end = start.withZoneSameInstant(ZoneId.of("UTC"));

        Period<ZonedDateTime> p = new Period<>(start, end);

        LOG.info("Timezone test - period: [" + p + "]");
    }
	
	/**
	 * Regression test for VFREEBUSY.
	 * When start/end are OffSetDateTime with UTC timeStamps, period.toInterval()
	 * must not re-apply systems timezone.
	 */
	@Test
	public void testUTCOffSetDateTimeNotShiftedBySystemTimezone() {
		//Simulated system timezone
		TimeZone.setDefault(TimeZone.getTimeZone("Asia/Bangkok"));
		
		//FREEBUSY:20250110T100000Z/20250110T103000Z
		OffsetDateTime start = OffsetDateTime.of(2025, 1, 10, 10, 0, 0, 0, ZoneOffset.UTC);
		OffsetDateTime end   = OffsetDateTime.of(2025, 1, 10, 10, 30, 0, 0, ZoneOffset.UTC);
		
		Period<OffsetDateTime> period = new Period<>(start, end);
		
		org.threeten.extra.Interval interval = period.toInterval(ZoneId.of("Asia/Bangkok"));
		
		assertEquals(start.toInstant(), interval.getStart(),
				"Start instant must not be shifted by system timezone");
		assertEquals(end.toInstant(), interval.getEnd(),
				"End instant must not be shifted by system timezone");
	}

    /**
     * Regression test for VFREEBUSY (#688).
     * When start/end are ZonedDateTime values, period.toInterval() must resolve them in the period's own
     * zone, not in the system timezone, also across an offset transition.
     */
    @ParameterizedTest
    @ValueSource(strings = {"UTC", "Asia/Bangkok", "Europe/Moscow"})
    public void testZonedDateTimeNotShiftedBySystemTimezone(String defaultTimeZone) {
        //Simulated system timezone
        TimeZone.setDefault(TimeZone.getTimeZone(defaultTimeZone));

        //22:00 CET before the Berlin spring transition (2024-03-31), plus eight hours is 07:00 CEST
        ZonedDateTime start = ZonedDateTime.of(2024, 3, 30, 22, 0, 0, 0, ZoneId.of("Europe/Berlin"));
        ZonedDateTime end = start.plusHours(8);

        Interval interval = new Period<>(start, end).toInterval();

        assertEquals(Interval.parse("2024-03-30T21:00:00Z/2024-03-31T05:00:00Z"), interval,
                "Interval must be resolved in the period's zone, not the system timezone");
    }

    /**
     * A duration is exact for every instance (RFC 5545, 3.8.5.3), so the interval of a zoned period with a
     * duration is not stretched over an offset transition (#688).
     */
    @Test
    public void testZonedDateTimeDurationNotStretchedByOffsetTransition() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        ZonedDateTime start = ZonedDateTime.of(2024, 3, 30, 22, 0, 0, 0, ZoneId.of("Europe/Berlin"));

        Interval interval = new Period<>(start, Duration.ofHours(8)).toInterval();

        assertEquals(Interval.parse("2024-03-30T21:00:00Z/2024-03-31T05:00:00Z"), interval,
                "Interval must be the start instant plus the duration");
    }

    /**
     * A floating period has no zone of its own, so it is still resolved in the supplied zone.
     */
    @Test
    public void testFloatingDateTimeResolvedInSuppliedZone() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Period<LocalDateTime> period = new Period<>(LocalDateTime.of(2024, 3, 30, 22, 0),
                LocalDateTime.of(2024, 3, 31, 6, 0));

        assertEquals(Interval.parse("2024-03-30T15:00:00Z/2024-03-30T23:00:00Z"),
                period.toInterval(ZoneId.of("Asia/Bangkok")),
                "Floating interval must be resolved in the supplied zone");
    }

    /**
     * Normalisation can pair a zoned start with a floating end: each boundary keeps its own rule (#688).
     */
    @Test
    public void testZonedDateTimeStartWithFloatingEnd() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        ZonedDateTime start = ZonedDateTime.of(2024, 3, 30, 22, 0, 0, 0, ZoneId.of("Europe/Berlin"));

        Period<Temporal> period = new Period<>(start, LocalDateTime.of(2024, 3, 31, 6, 0));

        assertEquals(Interval.parse("2024-03-30T21:00:00Z/2024-03-30T23:00:00Z"),
                period.toInterval(ZoneId.of("Asia/Bangkok")),
                "Zoned start must be resolved in its zone, floating end in the supplied zone");
    }
}
