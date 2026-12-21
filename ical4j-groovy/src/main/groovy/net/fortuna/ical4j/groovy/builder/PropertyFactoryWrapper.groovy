package net.fortuna.ical4j.groovy.builder

import net.fortuna.ical4j.model.*
import net.fortuna.ical4j.model.component.*
import net.fortuna.ical4j.model.parameter.*
import net.fortuna.ical4j.model.property.*
/**
 * A wrapper for the PropertyFactory that allows dynamic creation of properties
 * with a specified prefix and parameters.
 * This class extends AbstractFactory to provide custom instantiation logic.
 */
class PropertyFactoryWrapper extends AbstractFactory {

    Class propertyClass

    PropertyFactory factory

    def propertyPrefix

    PropertyFactoryWrapper(Class propClass, PropertyFactory factory) {
        this.propertyClass = propClass
        this.factory = factory
    }

    @Override
    Object newInstance(FactoryBuilderSupport builder, Object name, Object value, Map attributes) throws InstantiationException, IllegalAccessException {
        if (FactoryBuilderSupport.checkValueIsTypeNotString(value, name, propertyClass)) {
            return value.copy()
        }
        List<Parameter> parameters = (List<Parameter>) attributes.remove('parameters')
        if (parameters == null) {
            parameters = []
        }
        String propValue = attributes.remove('value')

        def property
        if (propValue != null) {
            property = factory.createProperty(new ParameterList(parameters), propValue)
        }
        else if (value != null) {
            property = factory.createProperty(new ParameterList(parameters), (String) value)
        } else {
            property = factory.createProperty()
        }
        property.prefix = propertyPrefix
        return property
    }

    void setChild(FactoryBuilderSupport build, Object parent, Object child) {
        if (child instanceof Parameter) {
            parent.add(child)
        }
    }
}
