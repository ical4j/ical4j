package net.fortuna.ical4j.model;

import net.fortuna.ical4j.util.CompatibilityHints;
import org.apache.commons.lang3.builder.EqualsBuilder;
import org.apache.commons.lang3.builder.HashCodeBuilder;
import java.io.Serializable;
import java.time.Period;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalAmount;
import java.util.Arrays;
import java.util.Date;
import java.util.Locale;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Support adapter for {@link java.time.temporal.TemporalAmount} representation in iCalendar format.
 */
public class TemporalAmountAdapter implements Serializable {

    // The relaxed patterns below are applied to untrusted property values. Possessive quantifiers and the
    // lookbehind keep matching linear in the value length, where the plain forms backtrack quadratically or
    // recurse once per repetition (StackOverflowError on long values).
    private static final Pattern LENIENT_TIME_ONLY = Pattern.compile("P(?:[+-]?[0-9]*+[MHS])++");

    private static final Pattern RELAXED_WEEKS_AND_DAYS = Pattern.compile("([+-])?P.[^W]*+W.[^D]*+D.*");

    private static final Pattern RELAXED_DAYS_SUFFIX = Pattern.compile("(?<!\\d)\\d+D");

    private final TemporalAmount duration;

    public TemporalAmountAdapter(TemporalAmount duration) {
        Objects.requireNonNull(duration, "duration");
        this.duration = duration;
    }

    public TemporalAmount getDuration() {
        return duration;
    }

    @Override
    public String toString() {
        return toString(LocalDateTime.now());
    }

    public String toString(Temporal seed) {
        String retVal;
        if (Duration.ZERO.equals(duration) || Period.ZERO.equals(duration)) {
            retVal = duration.toString();
        } else if (duration instanceof Period) {
            retVal = periodToString(((Period) duration).normalized(), seed);
        } else {
            retVal = durationToString((Duration) duration, seed);
        }
        return retVal;
    }

    /**
     * RFC 5545 §3.3.6 expresses a nominal duration either in weeks ({@code PnW}) or in days ({@code PnD}), and
     * has no designators for years or months. A {@link Period} of years or months has no fixed length, so it is
     * anchored to the seed: the number of calendar days between the seed and {@code seed.plus(period)} is rendered
     * as weeks when it is an exact multiple of seven, and as days otherwise. Truncating to whole weeks would lose
     * up to six days (issue #419).
     *
     * @param period a period instance
     * @param seed the temporal the period is applied to
     * @return a string representation of the period that is compliant with the RFC5545 specification.
     */
    private String periodToString(Period period, Temporal seed) {
        String retVal;
        var adjustedSeed = seed.plus(period);
        long days = Math.abs(seed.until(adjustedSeed, ChronoUnit.DAYS));
        if (days % 7 == 0) {
            retVal = String.format(Locale.US, "P%dW", days / 7);
        } else {
            retVal = String.format(Locale.US, "P%dD", days);
        }
        if (period.isNegative() && !retVal.startsWith("-")) {
            return "-" + retVal;
        } else {
            return retVal;
        }
    }

    /**
     * As the {@link Duration} implementation doesn't support string representation in days (to avoid
     * confusion with {@link Period}), we need to generate a string that does support days.
     *
     * @param duration a duration instance
     * @return a string representation of the duration that is compliant with the RFC5545 specification.
     */
    private String durationToString(Duration duration, Temporal seed) {
        String retVal;
        var absDuration = duration.abs();
        var adjustedSeed = seed.plus(absDuration);
        long days = 0;
        if (duration.getSeconds() != 0) {
            days = seed.until(adjustedSeed, ChronoUnit.DAYS);
        }

        if (days != 0) {
            // measure the remainder from the seed plus whole calendar days, as a calendar day is not always
            // 24 hours (e.g. across a daylight saving transition)..
            var remainder = Duration.between(seed.plus(days, ChronoUnit.DAYS), adjustedSeed);
            long hours = remainder.toHours();
            long minutes = remainder.toMinutesPart();
            long seconds = remainder.toSecondsPart();

            if (hours > 0) {
                if (seconds > 0) {
                    retVal = String.format(Locale.US, "P%dDT%dH%dM%dS", days, hours, minutes, seconds);
                } else if (minutes > 0) {
                    retVal = String.format(Locale.US, "P%dDT%dH%dM", days, hours, minutes);
                } else {
                    retVal = String.format(Locale.US, "P%dDT%dH", days, hours);
                }
            } else if (minutes > 0) {
                if (seconds > 0) {
                    retVal = String.format(Locale.US, "P%dDT%dM%dS", days, minutes, seconds);
                } else {
                    retVal = String.format(Locale.US, "P%dDT%dM", days, minutes);
                }
            } else if (seconds > 0) {
                retVal = String.format(Locale.US, "P%dDT%dS", days, seconds);
            } else {
                retVal = String.format(Locale.US, "P%dD", days);
            }
        } else {
            retVal = absDuration.toString();
        }

        if (duration.isNegative()) {
            return "-" + retVal;
        } else {
            return retVal;
        }
    }

    public Duration toDuration() {
        if (duration instanceof Duration) {
            return (Duration) duration;
        } else {
            var seed = LocalDateTime.now();
            long days = seed.until(seed.plus(duration), ChronoUnit.DAYS);
            return Duration.ofDays(days);
        }
    }

    public static TemporalAmountAdapter parse(String value) {
        return parse(value, CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING));
    }

    public static TemporalAmountAdapter parse(String value, boolean lenient) {
        TemporalAmount retVal;
        if (Arrays.asList("P", "PT").contains(value) && lenient) {
            retVal = Period.ZERO;
        }
        else if (value.matches("([+-])?P.*(W|D)")) {
            retVal = java.time.Period.parse(value);
        } else if (lenient && LENIENT_TIME_ONLY.matcher(value).matches()) {
            retVal = java.time.Duration.parse("PT" + value.substring(1));
        } else if (CompatibilityHints.isHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING) &&
            RELAXED_WEEKS_AND_DAYS.matcher(value).matches()) {
            var split = RELAXED_DAYS_SUFFIX.split(value);
            retVal = java.time.Period.parse(split[0]);
        } else {
            retVal = java.time.Duration.parse(value);
        }
        return new TemporalAmountAdapter(retVal);
    }

    public static TemporalAmountAdapter from(Temporal start, Temporal end) {
        if (start instanceof LocalDate && end instanceof LocalDate) {
            return from((LocalDate) start, (LocalDate) end);
        }
        return new TemporalAmountAdapter(Duration.between(start, end));
    }

    public static TemporalAmountAdapter from(LocalDate start, LocalDate end) {
        return new TemporalAmountAdapter(daysBetween(start, end));
    }

    public static TemporalAmountAdapter fromDateRange(Date start, Date end) {
        TemporalAmount duration;
        long durationMillis = end.getTime() - start.getTime();
        if (durationMillis % (24 * 60 * 60 * 1_000) == 0) {
            duration = java.time.Period.ofDays((int) (durationMillis / (24 * 60 * 60 * 1_000)));
        } else {
            duration = java.time.Duration.ofMillis(durationMillis);
        }
        return new TemporalAmountAdapter(duration);
    }

    @SuppressWarnings("deprecation")
    public static TemporalAmountAdapter from(Dur dur) {
        TemporalAmount duration;
        if (dur.getWeeks() > 0) {
            var p = Period.ofWeeks(dur.getWeeks());
            if (dur.isNegative()) {
                p = p.negated();
            }
            duration = p;
        } else {
            var d = Duration.ofDays(dur.getDays())
                    .plusHours(dur.getHours())
                    .plusMinutes(dur.getMinutes())
                    .plusSeconds(dur.getSeconds());
            if (dur.isNegative()) {
                d = d.negated();
            }
            duration = d;
        }
        return new TemporalAmountAdapter(duration);
    }

    /**
     * The length of a date range in days. {@link Period#between(LocalDate, LocalDate)} would count whole months and
     * years, whose length depends on the date they are added to, so the range would change length when it is applied
     * to another date.
     */
    private static Period daysBetween(LocalDate start, LocalDate end) {
        return Period.ofDays(Math.toIntExact(ChronoUnit.DAYS.between(start, end)));
    }

    private static LocalDate toLocalDate(Temporal temporal) {
        if (temporal instanceof Instant) {
            return LocalDate.ofInstant((Instant) temporal, ZoneOffset.UTC);
        }
        return LocalDate.from(temporal);
    }

    public static TemporalAmountAdapter between(Temporal t1, Temporal t2) {
        TemporalAmount difference;
        if (t1 instanceof LocalDate && t2 instanceof LocalDate) {
            difference = daysBetween((LocalDate) t1, (LocalDate) t2);
        } else if (t1 instanceof LocalDate || t2 instanceof LocalDate) {
            // a DATE and a DATE-TIME (e.g. DTSTART;VALUE=DATE with a timed DTEND): a Duration needs seconds on both
            // sides, so measure in whole days between the dates
            difference = daysBetween(toLocalDate(t1), toLocalDate(t2));
        } else {
            difference = Duration.between(t1, t2);
        }
        return new TemporalAmountAdapter(difference);
    }

    /**
     * Returns a date representing the end of this duration from the specified start date.
     * @param start the date to start the duration
     * @return the end of the duration as a date
     * @deprecated use <code>getDuration().addTo(start)</code>, where start is a {@link Temporal}
     */
    @Deprecated
    public final Date getTime(final Date start) {
        return Date.from(Instant.from(duration.addTo(start.toInstant())));
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;

        if (o == null || getClass() != o.getClass()) return false;

        var that = (TemporalAmountAdapter) o;

        return new EqualsBuilder()
                .append(duration, that.duration)
                .isEquals();
    }

    @Override
    public int hashCode() {
        return new HashCodeBuilder(17, 37)
                .append(duration)
                .toHashCode();
    }
}
