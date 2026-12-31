/**
 * Copyright (c) 2004-2021, Ben Fortuna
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
public class PropertyGreaterThanRule<T extends PropertyContainer> implements Predicate<T> {

    private final Comparable<Property> comparable;

    private final boolean inclusive;

    public PropertyGreaterThanRule(Comparable<Property> comparable) {
        this(comparable, false);
    }

    public PropertyGreaterThanRule(Comparable<Property> comparable, boolean inclusive) {
        this.comparable = comparable;
        this.inclusive = inclusive;
    }

    @Override
    public boolean test(T t) {
        // compare only the property the bound is for, as other properties are ordered by name
        List<Property> properties = comparable instanceof Property
                ? t.getProperties(((Property) comparable).getName()) : t.getProperties();
        // a negative result means the property is greater than the bound..
        if (inclusive) {
            return properties.stream().anyMatch(p -> comparable.compareTo(p) <= 0);
        } else {
            return properties.stream().anyMatch(p -> comparable.compareTo(p) < 0);
        }
    }
}
