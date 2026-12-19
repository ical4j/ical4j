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

import net.fortuna.ical4j.model.*;
import net.fortuna.ical4j.model.parameter.TzId;
import net.fortuna.ical4j.model.parameter.Value;
import net.fortuna.ical4j.util.CompatibilityHints;
import net.fortuna.ical4j.validate.ValidationEntry;
import net.fortuna.ical4j.validate.ValidationResult;
import org.jspecify.annotations.Nullable;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.time.temporal.Temporal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * $Id$
 * <p/>
 * Created on 11/08/2005
 * <p/>
 * Base class for properties with a list of dates as a value.
 *
 * Note that generics have been introduced as part of the migration to the new Java Date/Time API.
 * Date properties should now indicate the applicable {@link Temporal} type for the property.
 *
 * For example:
 *
 * <ul>
 *     <li>UTC-based properties should use {@link java.time.Instant} to represent UTC time</li>
 *     <li>Date-only properties should use {@link java.time.LocalDate} to represent a date value</li>
 *     <li>Date-time properties should use {@link java.time.ZonedDateTime} to represent a date-time value influenced by timezone rules</li>
 * </ul>
 *
 * @author Ben Fortuna
 */
public abstract class DateListProperty<T extends Temporal> extends Property {

    /**
     *
     */
    private static final long serialVersionUID = 5233773091972759919L;

    private final Value defaultValueParam;

    @SuppressWarnings("NullAway.Init") // unset only via the no-arg constructor, see package-info
    private DateList<T> dates;

    private transient @Nullable TimeZoneRegistry timeZoneRegistry;

    private @Nullable ZoneId defaultTimeZone;

    /**
     * @param name the property name
     */
    public DateListProperty(final String name) {
        this(name, new DateList<>());
    }

    /**
     * @param name       the property name
     * @param parameters property parameters
     */
    public DateListProperty(final String name, final ParameterList parameters, Value defaultValueParam) {
        super(name, parameters);
        // a PERIOD-valued RDATE sets only its periods, so start with no dates rather than null
        this.dates = new DateList<>();
        this.defaultValueParam = defaultValueParam;
    }

    /**
     * @param name  the property name
     * @param dates a list of initial dates for the property
     */
    public DateListProperty(final String name, final DateList<T> dates) {
        this(name, new ParameterList(), dates, Value.DATE_TIME);
    }

    /**
     * @param name       the property name
     * @param parameters property parameters
     * @param dates      a list of initial dates for the property
     */
    public DateListProperty(final String name, final ParameterList parameters, final DateList<T> dates,
                            Value defaultValueParam) {
        super(name, parameters);
        this.dates = dates;
        this.defaultValueParam = defaultValueParam;
    }

    /**
     * @return Returns the dates.
     */
    @SuppressWarnings("unchecked")
    public final List<T> getDates() {
        ZoneId zoneId = resolveZoneId();
        if (zoneId == null) {
            return dates.getDates();
        }
        //xxx: type T should always be ZonedDateTime where TZID parameter is specified..
        return dates.getDates().stream().map(date -> (T) TemporalAdapter.toLocalTime(date, zoneId))
                .collect(Collectors.toList());
    }

    // Resolve on typed access: a VTIMEZONE may follow the property that refers to it.
    final @Nullable ZoneId resolveZoneId() {
        Optional<TzId> tzId = getParameter(Parameter.TZID);
        if (tzId.isEmpty()) {
            return null;
        }
        try {
            return tzId.get().toZoneId(timeZoneRegistry);
        } catch (DateTimeException e) {
            // Under relaxed validation, keep the floating values and ignore the unknown TZID.
            if (CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_VALIDATION)) {
                return null;
            }
            throw e;
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void setValue(final String aValue) {
        Optional<TzId> tzId = getParameter(Parameter.TZID);
        if (tzId.isPresent()) {
            dates = (DateList<T>) DateList.parse(aValue, tzId.get(), timeZoneRegistry);
        } else if (defaultTimeZone != null) {
            dates = (DateList<T>) DateList.parse(aValue, defaultTimeZone);
        } else {
            dates = (DateList<T>) DateList.parse(aValue);
        }
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String getValue() {
        Optional<TzId> tzId = getParameter(Parameter.TZID);
        if (tzId.isPresent()) {
            ZoneId zoneId;
            try {
                zoneId = tzId.get().toZoneId(timeZoneRegistry);
            } catch (DateTimeException e) {
                // TZID resolved to no known zone: emit the values as parsed rather than fail, in every mode, so a
                // calendar that parsed can always be written back. Typed access (getDates) and validate() still
                // report the problem.
                return dates.toValueString();
            }
            try {
                return dates.toString(zoneId);
            } catch (DateTimeException e) {
                // a value that is not valid for its TZID (parsed leniently): emit the values as parsed, as above
                return dates.toValueString();
            }
        } else {
            return dates.toString();
        }
    }

    /**
     * Adds an ERROR entry to the result when this property carries a TZID that resolves to no known zone, mirroring
     * {@link DateProperty#validate()}. Value access tolerates such a TZID, but the calendar is still invalid.
     * VALUE=DATE and all-UTC values are skipped, as no timezone applies to them; the check never resolves the values
     * themselves, so it cannot throw because of the unresolvable zone.
     *
     * @param result the result to add to
     * @return the same result
     */
    ValidationResult validateTzId(ValidationResult result) {
        Optional<TzId> tzId = getParameter(Parameter.TZID);
        if (tzId.isEmpty() || Optional.of(Value.DATE).equals(getParameter(Parameter.VALUE))) {
            return result;
        }
        String valueText = dates != null ? dates.toValueString() : "";
        boolean allUtc = !valueText.isEmpty() && Arrays.stream(valueText.split(",")).allMatch(v -> v.endsWith("Z"));
        if (!allUtc) {
            try {
                tzId.get().toZoneId(timeZoneRegistry);
            } catch (DateTimeException e) {
                result.getEntries().add(new ValidationEntry("Unresolvable TZID [" + tzId.get().getValue() + "]",
                        ValidationEntry.Severity.ERROR, getName()));
            }
        }
        return result;
    }

    public void setTimeZoneRegistry(@Nullable TimeZoneRegistry timeZoneRegistry) {
        this.timeZoneRegistry = timeZoneRegistry;
    }

    /**
     * A default timezone may be specified for interpreting floating DATE-TIME values. In the absence of a default
     * timezone the system default timezone will be used.
     * @param defaultTimeZone a timezone identifier
     */
    public void setDefaultTimeZone(@Nullable ZoneId defaultTimeZone) {
        this.defaultTimeZone = defaultTimeZone;
    }
}
