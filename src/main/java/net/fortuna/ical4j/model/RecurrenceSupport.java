/*
 *  Copyright (c) 2023, Ben Fortuna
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

package net.fortuna.ical4j.model;

import net.fortuna.ical4j.model.component.CalendarComponent;
import net.fortuna.ical4j.model.property.RecurrenceId;
import net.fortuna.ical4j.util.Configurator;

import java.time.temporal.Temporal;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Interface for calendar components that support recurrence calculations.
 * This interface provides methods to calculate the recurrence set for a component
 * based on its start date, recurrence rules, and exception rules.
 *
 * @param <T> the type of calendar component that supports recurrence
 */
public interface RecurrenceSupport<T extends Component> extends PropertyContainer, Prototype<T> {

    /**
     * Calculates the recurrence set for this component using the specified period.
     * The recurrence set is derived from a combination of the component start date,
     * recurrence rules and dates, and exception rules and dates. Note that component
     * transparency and anniversary-style dates do not affect the resulting
     * intersection.
     * <p>If an explicit DURATION is not specified, the effective duration of each
     * returned period is derived from the DTSTART and DTEND or DUE properties.
     * If the component has no DURATION, DTEND or DUE, the effective duration is set
     * to PT0S</p>
     *
     * @param period a range to calculate recurrences for
     * @return a set of periods
     * @throws IllegalArgumentException if the recurrence or exception rules generate more periods than the limit
     * set by {@link #KEY_MAX_PERIODS}
     */
    <R extends Temporal> Set<Period<R>> calculateRecurrenceSet(final Period<? extends Temporal> period);

    /**
     * The configuration key for the most occurrences {@link #getOccurrences(Period)} returns. Each occurrence is a
     * full copy of the component, so without a limit a small recurring component with many properties and a
     * secondly or minutely rule can use up the heap (GHSA-64gr-c3f3-rcfr).
     * <p>The default value is {@value #DEFAULT_MAX_OCCURRENCES}. A value less than 1 corresponds to no maximum.</p>
     */
    String KEY_MAX_OCCURRENCES = "net.fortuna.ical4j.recur.maxoccurrences";

    /**
     * The default for {@link #KEY_MAX_OCCURRENCES}.
     */
    int DEFAULT_MAX_OCCURRENCES = 10_000;

    /**
     * The configuration key for the most periods {@link #calculateRecurrenceSet(Period)} generates from the
     * recurrence rules, or from the exception rules, of one component. The search for occurrences starts one
     * occurrence duration before the queried period, so that occurrences in progress are found; with a long DURATION
     * or a distant DTEND even a point query reaches back to DTSTART, and a secondly or minutely rule then yields an
     * occurrence for every interval since (GHSA-948p-w3h8-6prc). More throws {@link IllegalArgumentException}, as
     * the set would be incomplete.
     * <p>The default value is {@value #DEFAULT_MAX_PERIODS}. A value less than 1 corresponds to no maximum.</p>
     */
    String KEY_MAX_PERIODS = "net.fortuna.ical4j.recur.maxperiods";

    /**
     * The default for {@link #KEY_MAX_PERIODS}.
     */
    int DEFAULT_MAX_PERIODS = 100_000;

    /**
     * Returns a copy of this component for each occurrence in the specified period, with a RECURRENCE-ID for the
     * start of that occurrence.
     *
     * @param period a range to return occurrences for
     * @return the occurrences in the period
     * @throws IllegalArgumentException if the period contains more occurrences than the limit set by
     * {@link #KEY_MAX_OCCURRENCES}. Use {@link #calculateRecurrenceSet(Period)} for the occurrence periods alone, or
     * a shorter period.
     */
    default List<T> getOccurrences(Period<Temporal> period) {
        List<T> occurrences = new ArrayList<>();

        Set<Period<Temporal>> periods = RecurrenceSupport.this.calculateRecurrenceSet(period);
        // check before copying anything, as the copies are what use up the heap..
        int maxOccurrences = Configurator.getIntProperty(KEY_MAX_OCCURRENCES).orElse(DEFAULT_MAX_OCCURRENCES);
        if (maxOccurrences > 0 && periods.size() > maxOccurrences) {
            throw new IllegalArgumentException(String.format(
                    "%d occurrences in %s exceed the maximum of %d (%s)", periods.size(), period, maxOccurrences,
                    KEY_MAX_OCCURRENCES));
        }
        for (Period<Temporal> p : periods) {
            final T occurrence = this.copy();
            occurrence.add(new RecurrenceId<>(p.getStart()));
            occurrences.add(occurrence);
        }

        return occurrences;
    }
}
