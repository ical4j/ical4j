import net.fortuna.ical4j.model.ComponentList
import net.fortuna.ical4j.model.Dur
import net.fortuna.ical4j.model.ParameterList
import net.fortuna.ical4j.model.Period
import net.fortuna.ical4j.model.PropertyList
import net.fortuna.ical4j.model.component.VEvent
import net.fortuna.ical4j.model.parameter.Cn
import net.fortuna.ical4j.model.property.Summary
import org.codehaus.groovy.runtime.InvokerHelper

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

def custom = new DelegatingMetaClass(ParameterList)
custom.initialize()
// Direct assignment can bypass the list metaclass on Groovy 5 and 6.
InvokerHelper.getMetaClass(parameters).setProperty(parameters, 'metaClass', custom)
assert InvokerHelper.getMetaClass(parameters).is(custom)

def event = new VEvent(false)
assert new ComponentList([event]).all == [event]
