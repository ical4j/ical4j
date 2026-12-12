import net.fortuna.ical4j.model.Dur
import net.fortuna.ical4j.model.ParameterList
import net.fortuna.ical4j.model.Period
import net.fortuna.ical4j.model.PropertyList
import net.fortuna.ical4j.model.parameter.Cn
import net.fortuna.ical4j.model.property.Summary

import java.time.Instant

assert new Dur('P1D') + new Dur('P2D') == new Dur('P3D')

def start = Instant.parse('2025-01-01T00:00:00Z')
def first = new Period(start, start.plusSeconds(1))
def second = new Period(first.end, start.plusSeconds(2))
assert first + second == new Period(start, second.end)

def summary = new Summary('meeting')
def properties = new PropertyList() << summary
assert (new PropertyList() << properties).all == [summary]

def name = new Cn('Alice')
def parameters = new ParameterList() << name
assert (new ParameterList() << parameters).all == [name]
