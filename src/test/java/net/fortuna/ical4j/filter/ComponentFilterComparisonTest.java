/**
 * Copyright (c) 2026, Ben Fortuna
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
package net.fortuna.ical4j.filter;

import net.fortuna.ical4j.filter.expression.BinaryExpression;
import net.fortuna.ical4j.filter.expression.CollectionExpression;
import net.fortuna.ical4j.filter.expression.StringExpression;
import net.fortuna.ical4j.filter.expression.TargetExpression;
import net.fortuna.ical4j.model.component.VEvent;
import net.fortuna.ical4j.model.property.Sequence;
import net.fortuna.ical4j.model.property.Summary;
import net.fortuna.ical4j.model.property.Uid;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Comparison filters only compare the named property, with the usual meaning of each operator.
 */
public class ComponentFilterComparisonTest {

    @ParameterizedTest(name = "sequence {0} {1}")
    @CsvSource({
            "greaterThan, 1, false", "greaterThan, 2, false", "greaterThan, 3, true",
            "greaterThanEqual, 1, false", "greaterThanEqual, 2, true", "greaterThanEqual, 3, true",
            "lessThan, 1, true", "lessThan, 2, false", "lessThan, 3, false",
            "lessThanEqual, 1, true", "lessThanEqual, 2, true", "lessThanEqual, 3, false"
    })
    void comparesSequenceWithTwo(FilterExpression.Op operator, int sequence, boolean expected) {
        assertEquals(expected, matches(operator, "2", event(sequence)));
    }

    @ParameterizedTest(name = "sequence between 1 and 3: {0}")
    @CsvSource({"0, false", "1, true", "2, true", "3, true", "4, false"})
    void betweenIncludesBothBounds(int sequence, boolean expected) {
        var filter = new BinaryExpression(new TargetExpression("sequence"), FilterExpression.Op.between,
                new CollectionExpression(List.of("1", "3")));
        assertEquals(expected, new ComponentFilter<VEvent>().predicate(filter).test(event(sequence)));
    }

    @ParameterizedTest(name = "{0} without a sequence")
    @CsvSource({"greaterThan", "greaterThanEqual", "lessThan", "lessThanEqual"})
    void ignoresOtherProperties(FilterExpression.Op operator) {
        var event = new VEvent();
        event.add(new Summary("Test"));
        event.add(new Uid("1"));
        assertEquals(false, matches(operator, "2", event));
    }

    private static boolean matches(FilterExpression.Op operator, String bound, VEvent event) {
        var filter = new BinaryExpression(new TargetExpression("sequence"), operator, new StringExpression(bound));
        return new ComponentFilter<VEvent>().predicate(filter).test(event);
    }

    private static VEvent event(int sequence) {
        var event = new VEvent();
        event.add(new Summary("Test"));
        event.add(new Uid("1"));
        event.add(new Sequence(sequence));
        return event;
    }
}
