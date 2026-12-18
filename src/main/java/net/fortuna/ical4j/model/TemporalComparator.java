package net.fortuna.ical4j.model;

import net.fortuna.ical4j.util.TimeZones;
import org.jspecify.annotations.Nullable;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalUnit;
import java.util.Comparator;

/**
 * The purpose of this comparator is to compare two temporals regardless of type. Some temporal types are not
 * directly comparable, due to differences in supported units. For these cases we support hints to indicate how
 * they should be compared.
 *
 * Compare {@link Temporal} values based on a specified {@link ChronoUnit}.
 */
public class TemporalComparator implements Comparator<Temporal> {

    public static final TemporalComparator INSTANCE = new TemporalComparator();

    private final TemporalUnit defaultComparisonUnit;

    private final ZoneId defaultZoneId;

    public TemporalComparator() {
        this(ChronoUnit.SECONDS, TimeZones.getDefault().toZoneId());
    }

    public TemporalComparator(TemporalUnit defaultComparisonUnit) {
        this(defaultComparisonUnit, TimeZones.getDefault().toZoneId());
    }

    public TemporalComparator(ZoneId defaultZoneId) {
        this(ChronoUnit.SECONDS, defaultZoneId);
    }

    /**
     *
     * @param defaultComparisonUnit the fallback comparison unit if all other temporal comparisons are not applicable.
     */
    public TemporalComparator(TemporalUnit defaultComparisonUnit, ZoneId defaultZoneId) {
        this.defaultComparisonUnit = defaultComparisonUnit;
        this.defaultZoneId = defaultZoneId;
    }

    /**
     * The instant this comparator places a temporal at: an instant, offset or zoned date-time as itself, a floating
     * date-time in the default zone and a date at the start of its day in the default zone. Two temporals that
     * {@link #compare(Temporal, Temporal)} finds equal always resolve to the same instant (the reverse does not hold:
     * two offset date-times at the same instant with different offsets are not equal), so the instant is a key for
     * finding candidate matches without comparing against every value.
     *
     * @param temporal a temporal value
     * @return the instant, or null for a temporal type this comparator has no specific comparison for
     */
    @Nullable Instant toInstant(Temporal temporal) {
        if (temporal instanceof Instant) {
            return (Instant) temporal;
        } else if (temporal instanceof OffsetDateTime) {
            return ((OffsetDateTime) temporal).toInstant();
        } else if (temporal instanceof ZonedDateTime) {
            return ((ZonedDateTime) temporal).toInstant();
        } else if (temporal instanceof LocalDateTime) {
            return ZonedDateTime.of((LocalDateTime) temporal, defaultZoneId).toInstant();
        } else if (temporal instanceof LocalDate) {
            return ZonedDateTime.of(((LocalDate) temporal).atStartOfDay(), defaultZoneId).toInstant();
        }
        return null;
    }

    @Override
    public int compare(Temporal o1, Temporal o2) {
        if (o1 instanceof Instant) {
            var i1 = (Instant) o1;
            if (o2 instanceof Instant) {
                return compare(i1, (Instant) o2);
            } else if (o2 instanceof OffsetDateTime) {
                return compare(i1, (OffsetDateTime) o2);
            } else if (o2 instanceof ZonedDateTime) {
                return compare(i1, (ZonedDateTime) o2);
            } else if (o2 instanceof LocalDateTime) {
                return compare(i1, (LocalDateTime) o2);
            } else if (o2 instanceof LocalDate) {
                return compare(i1, (LocalDate) o2);
            }
        } else if (o1 instanceof OffsetDateTime) {
            var l1 = (OffsetDateTime) o1;
            if (o2 instanceof Instant) {
                return compare(l1, (Instant) o2);
            } else if (o2 instanceof ZonedDateTime) {
                return compare(l1, (ZonedDateTime) o2);
            } else if (o2 instanceof LocalDateTime) {
                return compare(l1, (LocalDateTime) o2);
            } else if (o2 instanceof LocalDate) {
                return compare(l1, (LocalDate) o2);
            }
        } else if (o1 instanceof ZonedDateTime) {
            var l1 = (ZonedDateTime) o1;
            if (o2 instanceof Instant) {
                return compare(l1, (Instant) o2);
            } else if (o2 instanceof OffsetDateTime) {
                return compare(l1, (OffsetDateTime) o2);
            } else if (o2 instanceof ZonedDateTime) {
                return compare(l1, (ZonedDateTime) o2);
            } else if (o2 instanceof LocalDateTime) {
                return compare(l1, (LocalDateTime) o2);
            } else if (o2 instanceof LocalDate) {
                return compare(l1, (LocalDate) o2);
            }
        } else if (o1 instanceof LocalDateTime) {
            var l1 = (LocalDateTime) o1;
            if (o2 instanceof Instant) {
                return compare(l1, (Instant) o2);
            } else if (o2 instanceof OffsetDateTime) {
                return compare(l1, (OffsetDateTime) o2);
            } else if (o2 instanceof ZonedDateTime) {
                return compare(l1, (ZonedDateTime) o2);
            } else if (o2 instanceof LocalDateTime) {
                return compare(l1, (LocalDateTime) o2);
            } else if (o2 instanceof LocalDate) {
                return compare(l1, (LocalDate) o2);
            }
        } else if (o1 instanceof LocalDate) {
            var l1 = (LocalDate) o1;
            if (o2 instanceof Instant) {
                return compare(l1, (Instant) o2);
            } else if (o2 instanceof OffsetDateTime) {
                return compare(l1, (OffsetDateTime) o2);
            } else if (o2 instanceof ZonedDateTime) {
                return compare(l1, (ZonedDateTime) o2);
            } else if (o2 instanceof LocalDateTime) {
                return compare(l1, (LocalDateTime) o2);
            } else if (o2 instanceof LocalDate) {
                return compare(l1, (LocalDate) o2);
            }
        }
        // sort ascending by default..
        long diff = defaultComparisonUnit.between(o2, o1);
        return diff > 0 ? Integer.MAX_VALUE : diff < 0 ? Integer.MIN_VALUE : 0;
    }

    /**
     * Specific comparisons for supported temporal types.
     * @param o1 first instant
     * @param o2 second instant
     * @return less than zero if o1 is before o2, zero if equal, greater than zero if o1 is after o2
     */
    public int compare(Instant o1, Instant o2) {
        return o1.compareTo(o2);
    }

    /**
     * Specific comparisons for supported temporal types.
     * @param o1 first instant
     * @param o2 second instant
     * @return less than zero if o1 is before o2, zero if equal, greater than zero if o1 is after o2
     */
    public int compare(OffsetDateTime o1, OffsetDateTime o2) {
        return o1.compareTo(o2);
    }

    /**
     * Specific comparisons for supported temporal types.
     * @param o1 first instant
     * @param o2 second instant
     * @return less than zero if o1 is before o2, zero if equal, greater than zero if o1 is after o2
     */
    public int compare(LocalDateTime o1, LocalDateTime o2) {
        return o1.compareTo(o2);
    }

    /**
     * Specific comparisons for supported temporal types.
     * @param o1 first instant
     * @param o2 second instant
     * @return less than zero if o1 is before o2, zero if equal, greater than zero if o1 is after o2
     */
    public int compare(ZonedDateTime o1, ZonedDateTime o2) {
        return o1.toInstant().compareTo(o2.toInstant());
    }

    /**
     * Specific comparisons for supported temporal types.
     * @param o1 first instant
     * @param o2 second instant
     * @return less than zero if o1 is before o2, zero if equal, greater than zero if o1 is after o2
     */
    public int compare(LocalDate o1, LocalDate o2) {
        return o1.compareTo(o2);
    }

    ///////////////////////////////////////////////////////////////
    // Handle incompatible temporal type comparisons...
    ///////////////////////////////////////////////////////////////

    public int compare(Instant o1, LocalDateTime o2) {
        return o1.compareTo(ZonedDateTime.of(o2, defaultZoneId).toInstant());
    }
    public int compare(LocalDateTime o1, Instant o2) {
        return ZonedDateTime.of(o1, defaultZoneId).toInstant().compareTo(o2);
    }

    public int compare(Instant o1, OffsetDateTime o2) {
        return o1.compareTo(o2.toInstant());
    }

    public int compare(OffsetDateTime o1, Instant o2) {
        return o1.toInstant().compareTo(o2);
    }

    public int compare(Instant o1, ZonedDateTime o2) {
        return o1.compareTo(o2.toInstant());
    }
    public int compare(ZonedDateTime o1, Instant o2) {
        return o1.toInstant().compareTo(o2);
    }

    public int compare(OffsetDateTime o1, LocalDateTime o2) {
        return o1.compareTo(OffsetDateTime.of(o2, defaultZoneId.getRules().getOffset(o2)));
    }
    public int compare(LocalDateTime o1, OffsetDateTime o2) {
        return OffsetDateTime.of(o1, defaultZoneId.getRules().getOffset(o1)).compareTo(o2);
    }

    public int compare(OffsetDateTime o1, ZonedDateTime o2) {
        return o1.toInstant().compareTo(o2.toInstant());
    }
    public int compare(ZonedDateTime o1, OffsetDateTime o2) {
        return o1.toInstant().compareTo(o2.toInstant());
    }

    public int compare(LocalDateTime o1, ZonedDateTime o2) {
        return ZonedDateTime.of(o1, defaultZoneId).toInstant().compareTo(o2.toInstant());
    }
    public int compare(ZonedDateTime o1, LocalDateTime o2) {
        return o1.toInstant().compareTo(ZonedDateTime.of(o2, defaultZoneId).toInstant());
    }


    public int compare(Instant o1, LocalDate o2) {
        return compare(o1, o2.atStartOfDay());
    }
    public int compare(LocalDate o1, Instant o2) {
        return compare(o1.atStartOfDay(), o2);
    }


    public int compare(OffsetDateTime o1, LocalDate o2) {
        return compare(o1, o2.atStartOfDay());
    }
    public int compare(LocalDate o1, OffsetDateTime o2) {
        return compare(o1.atStartOfDay(), o2);
    }


    public int compare(ZonedDateTime o1, LocalDate o2) {
        return compare(o1, o2.atStartOfDay().atZone(defaultZoneId));
    }
    public int compare(LocalDate o1, ZonedDateTime o2) {
        return compare(o1.atStartOfDay().atZone(defaultZoneId), o2);
    }


    public int compare(LocalDateTime o1, LocalDate o2) {
        return compare(o1, o2.atStartOfDay());
    }
    public int compare(LocalDate o1, LocalDateTime o2) {
        return compare(o1.atStartOfDay(), o2);
    }
}
