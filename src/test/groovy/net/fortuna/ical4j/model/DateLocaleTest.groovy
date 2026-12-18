package net.fortuna.ical4j.model

import spock.lang.Specification

import java.text.SimpleDateFormat

/**
 * iCalendar DATE and DATE-TIME values are proleptic Gregorian (RFC 5545 sections 3.3.4 and 3.3.5),
 * so neither reading nor writing one may follow the default locale. A locale whose calendar is not
 * Gregorian (th-TH resolves to a BuddhistCalendar, ja-JP-u-ca-japanese to a
 * JapaneseImperialCalendar) otherwise shifts the year by the era offset.
 */
class DateLocaleTest extends Specification {

    static final java.util.TimeZone UTC = java.util.TimeZone.getTimeZone('UTC')

    Locale previous = Locale.getDefault()

    def cleanup() {
        Locale.setDefault(previous)
    }

    def 'a date is written with a gregorian year'() {
        given: 'a default locale whose calendar is not gregorian'
        Locale.setDefault(Locale.forLanguageTag(languageTag))

        expect: 'the value written is the one read'
        new Date('20021009').toString() == '20021009'

        where:
        languageTag << ['th-TH', 'ja-JP-u-ca-japanese']
    }

    def 'a date read with an explicit pattern is read as gregorian'() {
        given: 'a default locale whose calendar is not gregorian'
        Locale.setDefault(Locale.forLanguageTag(languageTag))

        expect: 'an rfc 3339 date is the same day as the iCalendar form of it'
        new Date('2002-10-09', 'yyyy-MM-dd').time == new Date('20021009').time

        where:
        languageTag << ['th-TH', 'ja-JP-u-ca-japanese']
    }

    def 'a format for an unrecognised pattern reads a gregorian year'() {
        given: 'a default locale whose calendar is not gregorian'
        Locale.setDefault(Locale.forLanguageTag(languageTag))

        and: 'a format derived from a pattern with no optimised form'
        def format = CalendarDateFormatFactory.getInstance('yyyy-MM-dd')
        format.timeZone = UTC

        and: 'the same pattern read as gregorian'
        def gregorian = new SimpleDateFormat('yyyy-MM-dd', Locale.ROOT)
        gregorian.timeZone = UTC

        expect: 'both read the same instant'
        format.parse('2002-10-09') == gregorian.parse('2002-10-09')

        where:
        languageTag << ['th-TH', 'ja-JP-u-ca-japanese']
    }
}
