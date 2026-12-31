/*
 *  Copyright (c) 2004-2021, Ben Fortuna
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
package net.fortuna.ical4j.filter.predicate;

import net.fortuna.ical4j.model.Property;
import net.fortuna.ical4j.model.PropertyContainer;

import java.util.List;
import java.util.function.Predicate;

/**
 * Test for a property that is by comparison greater than the provided value.
 *
 * @param <T>
 */
public class PropertyInRangeRule<T extends PropertyContainer> implements Predicate<T> {

    private final Comparable<Property> lowerBound;

    private final Comparable<Property> upperBound;

    private final boolean inclusive;

    public PropertyInRangeRule(Comparable<Property> lowerBound, Comparable<Property> upperBound) {
        this(lowerBound, upperBound, false);
    }

    public PropertyInRangeRule(Comparable<Property> lowerBound, Comparable<Property> upperBound, boolean inclusive) {
        this.lowerBound = lowerBound;
        this.upperBound = upperBound;
        this.inclusive = inclusive;
    }

    @Override
    public boolean test(T t) {
        // compare only the property the bounds are for, as other properties are ordered by name
        List<Property> properties = lowerBound instanceof Property
                ? t.getProperties(((Property) lowerBound).getName()) : t.getProperties();
        if (inclusive) {
            return properties.stream()
                    .anyMatch(p -> lowerBound.compareTo(p) <= 0 && upperBound.compareTo(p) >= 0);
        } else {
            return properties.stream()
                    .anyMatch(p -> lowerBound.compareTo(p) < 0 && upperBound.compareTo(p) > 0);
        }
    }
}
