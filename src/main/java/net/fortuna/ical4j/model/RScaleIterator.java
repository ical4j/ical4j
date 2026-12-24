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

import net.fortuna.ical4j.transform.recurrence.Frequency;
import org.jspecify.annotations.Nullable;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.temporal.Temporal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.TreeSet;

/**
 * The distinct occurrences, in order, of a rule that is calculated in the calendar of its RSCALE rule part. They
 * start at the seed, or for a rule without a COUNT at a date near the start of the search, and end as COUNT and
 * UNTIL specify.
 *
 * @param <T> the temporal type of the seed
 */
final class RScaleIterator<T extends Temporal> implements Iterator<T> {

    private static final Duration REPEAT_WINDOW = Duration.ofDays(2);

    private final Recur<T> recur;

    private final RScalePeriods<T> periods;

    private final T seed;

    private final @Nullable Temporal end;

    private long nextPeriod;

    private int emptyPeriods;

    private int occurrences;

    /**
     * The candidates of a period that was read ahead.
     */
    private @Nullable List<T> readAhead;

    private final Deque<T> candidates = new ArrayDeque<>();

    /**
     * The occurrences that a later period of an HOURLY or MINUTELY rule can repeat: after a clock goes back by part of
     * an hour, BYMINUTE can select times from before the change. A change is at most a day, so older ones are removed,
     * which leaves at most one for every second of {@link #REPEAT_WINDOW}.
     */
    private final TreeSet<T> repeatable = new TreeSet<>(TemporalComparator.INSTANCE);

    private boolean finished;

    private @Nullable T next;

    /**
     * @param recur   a rule
     * @param periods the periods of the rule
     * @param seed    the start date of the first instance of the recurrence
     * @param start   the start of the search. Earlier occurrences may be returned.
     * @param end     the end of the search, inclusive, or null to search until the rule ends
     */
    RScaleIterator(Recur<T> recur, RScalePeriods<T> periods, T seed, Temporal start, @Nullable Temporal end) {
        this.recur = recur;
        this.periods = periods;
        this.seed = seed;
        this.end = end;
        // occurrences before the start are only needed to count them..
        this.nextPeriod = recur.hasCount() ? periods.getFirstPeriod() : periods.getFirstPeriod(seed, start);
    }

    @Override
    public boolean hasNext() {
        while (next == null && !finished) {
            if (Thread.currentThread().isInterrupted()) {
                throw new RuntimeException("Thread was interrupted during recurrence generation");
            }
            final T candidate = candidates.poll();
            if (candidate == null) {
                finished = !readPeriod();
            } else if (isAfterEnd(candidate) || (recur.hasCount() && occurrences >= recur.getCount())) {
                finished = true;
            } else if (!TemporalAdapter.isBefore(candidate, seed) && !isRepeated(candidate)) {
                occurrences++;
                next = candidate;
            }
        }
        return next != null;
    }

    @Override
    public T next() {
        if (!hasNext() || next == null) {
            throw new NoSuchElementException();
        }
        final T result = next;
        next = null;
        return result;
    }

    /**
     * Whether an occurrence was already returned. Only a zone has clock changes. The periods of a SECONDLY rule are
     * elapsed time that no part expands, and longer periods than an hour only share dates with the next one, which
     * {@link #readPeriod()} merges.
     */
    private boolean isRepeated(T date) {
        if (!(date instanceof ZonedDateTime)
                || (recur.getFrequency() != Frequency.HOURLY && recur.getFrequency() != Frequency.MINUTELY)) {
            return false;
        }
        if (!repeatable.add(date)) {
            return true;
        }
        final Temporal oldest = repeatable.last().minus(REPEAT_WINDOW);
        while (TemporalAdapter.isBefore(repeatable.first(), oldest)) {
            repeatable.pollFirst();
        }
        return false;
    }

    /**
     * Reads the candidates of the next period.
     * @return false if there are no more periods to search
     */
    private boolean readPeriod() {
        List<T> current = readAhead != null ? readAhead : readCandidates();
        readAhead = null;
        if (current == null) {
            return false;
        }
        if (!current.isEmpty() && periods.isOverlapping(seed)) {
            // Dates that SKIP or a clock change moved can be the same as those of the next period, or later than some
            // of them, so hold back the ones that are not before the next period..
            List<T> following = readCandidates();
            if (following != null && !following.isEmpty()
                    && !TemporalAdapter.isBefore(current.get(current.size() - 1), following.get(0))) {
                final T first = following.get(0);
                final TreeSet<T> merged = new TreeSet<>(TemporalComparator.INSTANCE);
                merged.addAll(current);
                merged.addAll(following);
                current = new ArrayList<>(merged.headSet(first));
                following = new ArrayList<>(merged.tailSet(first));
            }
            readAhead = following;
        }
        candidates.addAll(current);
        return true;
    }

    /**
     * @return the candidates of the next period, which may be none, or null if there are no more periods to search
     */
    private @Nullable List<T> readCandidates() {
        final int maxEmptyPeriods = recur.getMaxIncrementCount();
        if (maxEmptyPeriods > 0 && emptyPeriods > maxEmptyPeriods) {
            return null;
        }
        final T period = periods.getPeriod(seed, nextPeriod);
        if (period == null) {
            return null;
        }
        final List<T> dates = recur.getRScaleCandidates(seed, nextPeriod);
        if (!dates.isEmpty()) {
            emptyPeriods = 0;
            nextPeriod++;
            return dates;
        }
        emptyPeriods++;
        // later periods don't have dates before the one representing this period..
        if (isAfterEnd(period)) {
            return null;
        }
        nextPeriod = periods.getNextPeriod(seed, period, nextPeriod);
        return dates;
    }

    private boolean isAfterEnd(T date) {
        return (end != null && TemporalAdapter.isAfter(date, end))
                || (recur.getUntil() != null && TemporalAdapter.isAfter(date, recur.getUntil()));
    }
}
