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

import org.jspecify.annotations.Nullable;

import java.time.temporal.ChronoUnit;
import java.time.temporal.Temporal;
import java.time.temporal.TemporalUnit;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Objects;
import java.util.Spliterators;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

final class RecurDateSpliterator<T extends Temporal> extends Spliterators.AbstractSpliterator<T> {

    private final Recur<T> recur;
    private final T seed;
    private final Temporal periodStart;
    private final Temporal periodEnd;
    private final int maxCount;

    private int generatedCount;

    private T candidateSeed;
    private long incrementMultiplier = 1;

    private @Nullable T lastCandidate = null;

    private @Nullable Iterator<T> candidates = null;

    /**
     * The distinct occurrences from the seed, counted against COUNT. Periods may repeat a candidate, which is one
     * occurrence and is returned once.
     */
    private final HashSet<T> occurrences = new HashSet<>();

    private int noCandidateIncrementCount = 0;
    private final AtomicInteger skipBudget = new AtomicInteger(Recur.SKIP_BUDGET);

    /**
     * The point one interval before the period start, from which candidates are searched. A date-only period start
     * does not support a sub-daily frequency's unit, so it is moved back by whole days covering at least one interval.
     */
    private static Temporal searchStart(Recur<?> recur, Temporal periodStart) {
        final TemporalUnit unit = recur.getCalIncField();
        final long interval = Math.max(recur.getInterval(), 1);
        if (periodStart.isSupported(unit)) {
            return periodStart.minus(interval, unit);
        }
        final long days = unit.getDuration().multipliedBy(interval).toDays() + 1;
        return periodStart.minus(days, ChronoUnit.DAYS);
    }

    RecurDateSpliterator(Recur<T> recur, T seed, Temporal periodStart, Temporal periodEnd, int maxCount) {
        super(maxCount > 0 ? maxCount : Long.MAX_VALUE, ORDERED | DISTINCT | NONNULL);
        this.recur = recur;
        this.seed = seed;
        this.periodStart = periodStart;
        this.periodEnd = periodEnd;
        this.maxCount = maxCount;

        generatedCount = 0;

        candidateSeed = seed;

        // optimize the start time for selecting candidates
        // (only applicable where a COUNT is not specified)
        if (!recur.hasCount()) {
            final Temporal searchStart = searchStart(recur, periodStart);
            // Use and exponential approach to increment the candidate seed until it's after the period start.
            T incremented = recur.increment(seed, incrementMultiplier);
            while (TemporalAdapter.isBefore(incremented, searchStart)) {
                candidateSeed = incremented;
                incrementMultiplier *= 2;
                if (candidateSeed == null) {
                    break;
                }
                incremented = recur.increment(seed, incrementMultiplier);
            }
            // Now let's make a binary search between the last candidate seed and the current one to find the optimal candidate seed to start with.
            long low = Math.max(1, incrementMultiplier / 2); // last before
            long high = incrementMultiplier; // first after
            while (low < high) {
                long mid = (low + high) / 2;
                incremented = recur.increment(seed, mid);
                if (TemporalAdapter.isBefore(incremented, searchStart)) {
                    candidateSeed = incremented;
                    low = mid + 1;
                } else {
                    high = mid;
                }
            }
            incrementMultiplier = low;
        }
    }

    @Override
    public boolean tryAdvance(Consumer<? super T> action) {
        boolean advance = maxCount < 0 || generatedCount < maxCount;
        if (advance) {
            advance = isWithinEndBoundaries(lastCandidate);
        }

        if (advance) {
            // generate new candidate list..
            while (candidates == null || !candidates.hasNext()) {
                if (Thread.currentThread().isInterrupted()) {
                    throw new RuntimeException("Thread was interrupted during recurrence generation");
                }

                // rootSeed = date used for the seed for the RRule at the
                //            start of the first period.
                // candidateSeed = date used for the start of
                //                 the current period.
                candidates = recur.getCandidates(seed, candidateSeed).iterator();

                if (!candidates.hasNext()) {
                    noCandidateIncrementCount++;
                    if (((recur.getMaxIncrementCount() > 0) && (noCandidateIncrementCount > recur.getMaxIncrementCount())) || !isWithinEndBoundaries(candidateSeed)) {
                        advance = false;
                        break;
                    }
                } else {
                    noCandidateIncrementCount = 0;
                    skipBudget.set(Recur.SKIP_BUDGET);
                }
                if (!candidates.hasNext()) {
                    incrementMultiplier = recur.skipExcludedHours(seed, candidateSeed, incrementMultiplier, skipBudget);
                    if (incrementMultiplier < 0) {
                        advance = false;
                        break;
                    }
                }
                candidateSeed = recur.increment(seed, incrementMultiplier++);
            }
        }

        if (advance) {
            // iterate current candidate list..
            lastCandidate = Objects.requireNonNull(candidates).next();
            // don't count candidates that occur before the seed date..
            if (!TemporalAdapter.isBefore(lastCandidate, seed) && (!recur.hasCount() || occurrences.add(lastCandidate))) {
                // candidates outside the period are only counted..
                if (!TemporalAdapter.isBefore(lastCandidate, periodStart) && !TemporalAdapter.isAfter(lastCandidate, periodEnd)
                        && (recur.getUntil() == null || !TemporalAdapter.isAfter(lastCandidate, recur.getUntil()))) {

                    generatedCount++;
                    action.accept(lastCandidate);
                }
            }
        }
        return advance;
    }

    private boolean isWithinEndBoundaries(@Nullable T candidate) {
        boolean advance = true;
        if (recur.getUntil() != null && candidate != null && TemporalAdapter.isAfter(candidate, recur.getUntil())) {
            advance = false;
        } else if (periodEnd != null && candidate != null && TemporalAdapter.isAfter(candidate, periodEnd)) {
            advance = false;
        } else if (recur.hasCount() && occurrences.size() >= recur.getCount()) {
            advance = false;
        }
        return advance;
    }
}