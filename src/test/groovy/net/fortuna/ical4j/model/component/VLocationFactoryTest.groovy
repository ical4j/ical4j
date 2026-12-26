package net.fortuna.ical4j.model.component


import net.fortuna.ical4j.groovy.builder.ContentBuilder
import spock.lang.Specification

class VLocationFactoryTest extends Specification {

    def 'verify vlocation creation'() {
        given: 'a content builder'
        ContentBuilder builder = []

        when: 'a vlocation spec is provided'
        VLocation location = builder.vlocation() {
            uid '1'
        }

        then: 'result is as expected'
        location.propertyList.uid[0].value == '1'
    }
}
