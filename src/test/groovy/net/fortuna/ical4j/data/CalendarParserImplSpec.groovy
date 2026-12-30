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
package net.fortuna.ical4j.data

import net.fortuna.ical4j.model.Calendar
import net.fortuna.ical4j.util.Calendars
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Specification

import static net.fortuna.ical4j.util.CompatibilityHints.KEY_RELAXED_PARSING
import static net.fortuna.ical4j.util.CompatibilityHints.KEY_RELAXED_UNFOLDING

class CalendarParserImplSpec extends Specification {

	def 'verify parsing of VEVENT properties'() {
		setup:
		String input = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n$contentLines\r\nEND:VEVENT\r\nEND:VCALENDAR"
		
		expect:
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))
		assert calendar.getComponents()[0].properties[0] as String == expectedProperty
		
		where:
		contentLines																								| expectedProperty
		'ATTENDEE;ROLE=CHAIR;PARTSTAT=ACCEPTED;CN="participant";\r\n RSVP=FALSE:mailto:participant@somewhere.com'	| 'ATTENDEE;ROLE=CHAIR;PARTSTAT=ACCEPTED;CN=participant;RSVP=FALSE:mailto:participant@somewhere.com\r\n'
	}
	
	def 'verify parsing of calendar properties'() {
		setup: 'a raw line break inside a parameter value, which only relaxed parsing reads as part of it'
		String input = "BEGIN:VCALENDAR\r\n$contentLines\r\nEND:VCALENDAR"
		compatibilityHints.each {
			CompatibilityHints.setHintEnabled(it, true)
		}

		expect:
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))
		assert calendar.getProperties()[0] as String == expectedProperty

		cleanup:
		compatibilityHints.each {
			CompatibilityHints.clearHintEnabled(it)
		}

		where:
		contentLines																																			| compatibilityHints		| expectedProperty
//		'PRODID;X-NO-QUOTES=a\nb;X-QUOTES="a\nb":sample'																										| [KEY_RELAXED_PARSING]		| 'PRODID;X-NO-QUOTES=a\\nb;X-QUOTES="a\\nb":sample\r\n'
		'X-APPLE-STRUCTURED-LOCATION;VALUE=URI;X-APPLE-ABUID="ab://Home";X-TITLE=1 Infinite Loop\nCupertino CA 95014\nUnited States:geo:37.331684,-122.030758'	| [KEY_RELAXED_PARSING]		| 'X-APPLE-STRUCTURED-LOCATION;VALUE=URI;X-APPLE-ABUID="ab://Home";X-TITLE=1 Infinite Loop^nCupertino CA 95014^nUnited States:geo:37.331684,-122.030758\r\n'
	}
	
	def 'verify parsing of calendar file'() {
		setup:
		compatibilityHints.each {
			CompatibilityHints.setHintEnabled(it, true)
		}
		
		expect:
		Calendar calendar = Calendars.load(CalendarParserImplSpec.getResource(resource))
		
		cleanup:
		compatibilityHints.each {
			CompatibilityHints.clearHintEnabled(it)
		}

		where:
		resource							| compatibilityHints
		'/samples/valid/bhav23-1.ics'	| []
		'/samples/invalid/bhav23-2.ics'	| [KEY_RELAXED_UNFOLDING, KEY_RELAXED_PARSING]
		'/samples/valid/blankTzid.ics'  | []
		'/samples/invalid/sogo-geo-escaped-semicolon.ics' | [KEY_RELAXED_PARSING]
		'/samples/valid/bitfire1.ics' | []
		'/samples/valid/maritz.ics' | [KEY_RELAXED_PARSING]
	}

	def 'verify parsing empty lines'() {
		setup:
		String input = "BEGIN:VCALENDAR\r\n\r\n$contentLines\r\nEND:VCALENDAR"
		compatibilityHints.each {
			CompatibilityHints.setHintEnabled(it, true)
		}

		expect:
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))
		assert calendar.getComponents()[0].properties.size() == 24

		cleanup:
		compatibilityHints.each {
			CompatibilityHints.clearHintEnabled(it)
		}

		where:
		contentLines << ['''BEGIN:VEVENT

CLASS:
CREATED:20121015T070600Z
DTSTART:20121018T020000Z
LAST-MODIFIED:20140815T175058Z
LOCATION:somewhere
ORGANIZER;CN=somesystem:mailto:foo@bar.com
PRIORITY:5
DTSTAMP:20121015T070600Z
SEQUENCE:1
STATUS:CONFIRMED
SUMMARY:Scrum Gathering
\tTest Automation
TRANSP:TRANSPARENT
UID:a5f13918-e1a8-4035-ac92-44a412315b00
DTEND:20121018T040000Z
ATTENDEE;CN=foo@bar.com;PARTSTAT=NEEDS-ACTION;ROLE=REQ-PARTI
\tCIPANT;RSVP=TRUE:mailto:foo@bar.com;
X-ALT-DESC;FMTTYPE=text/html:<!DOCTYPE HTML PUBLIC "-//W3C//DTD HTML 3.2//E
\tN">\\n<HTML>\\n<HEAD>\\n<META NAME="Generator" CONTENT="MS Exchange Server "v
\tersion 08.00.0681.000">\\n<TITLE></TITLE>\\n</HEAD>\\n<BODY>\\n<!-- Converted
\tfrom text/rtf format -->\\n\\n<P DIR=LTR ALIGN=JUSTIFY><SPAN LANG="en-us"><F
\tONT FACE="Times New Roman"><p><img border="0" alt="" src="http://example.com" />
:
:
:
X-MICROSOFT-CDO-BUSYSTATUS:FREE
X-MICROSOFT-CDO-INSTTYPE:0
X-MICROSOFT-CDO-INTENDEDSTATUS:BUSY
X-MICROSOFT-CDO-ALLDAYEVENT:FALSE
X-MICROSOFT-CDO-IMPORTANCE:1
X-MS-OLK-CONFTYPE:0
X-MICROSOFT-CDO-ATTENDEE-CRITICAL-CHANGE:20121015T070600Z
X-MICROSOFT-CDO-OWNER-CRITICAL-CHANGE:20121015T070600Z
BEGIN:VALARM

ACTION:DISPLAY
TRIGGER;VALUE=DURATION:-PT15M
DESCRIPTION:REMINDER
RELATED=START:-PT00H15M00S
END:VALARM

END:VEVENT
''']
		compatibilityHints << [[KEY_RELAXED_UNFOLDING, KEY_RELAXED_PARSING]]
	}

	def 'verify parsing trailing whitespace'() {
		setup: 'a calendar whose BEGIN/END lines carry trailing spaces or are followed by whitespace-only lines (#175)'
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT$componentTrailer\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\nDTSTART:20240101T100000Z\r\n" +
				"END:VEVENT$componentTrailer\r\nEND:VCALENDAR$calendarTrailer"

		when: 'the calendar is parsed in strict mode'
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))

		then: 'the calendar and its event are parsed with their proper names'
		calendar.getComponents().size() == 1
		calendar.getComponents()[0].name == 'VEVENT'
		calendar.getComponents()[0].properties.size() == 3

		where:
		componentTrailer	| calendarTrailer
		''					| '   '
		''					| '   \r\n'
		''					| '\r\n   \r\n'
		''					| '\r\n\t\r\n\r\n'
		'  '				| '  \r\n'
	}

	def 'verify a BEGIN or END line is not parsed as a property'() {
		setup: 'a calendar whose nested delimiters carry whitespace before the colon, or a lower case name'
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\n" +
				"$contentLines\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed in strict mode and its output parsed again'
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))
		Calendar reparsed = new CalendarBuilder().build(new StringReader(calendar.toString()))

		then: 'the line delimits a component, so no property named BEGIN or END is built'
		calendar.getComponents().collectMany { it.getProperties().collect { p -> p.name.toUpperCase() } }
				.every { it != 'BEGIN' && it != 'END' }

		and: 'the calendar that is written has the component structure that was parsed'
		calendar.getComponents().size() == expectedComponents
		reparsed.getComponents().size() == expectedComponents
		reparsed.toString() == calendar.toString()

		where:
		contentLines                                                                         | expectedComponents
		'BEGIN :VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT15M\r\nEND :VALARM'                   | 1
		'begin:VALARM\r\nACTION:DISPLAY\r\nTRIGGER:-PT15M\r\nend:VALARM'                     | 1
		'END :VEVENT\r\nBEGIN :VEVENT\r\nUID:2\r\nDTSTAMP:20240101T000000Z\r\nSUMMARY:added' | 2
	}

	def 'verify a content line is not parsed as the BEGIN delimiter of a calendar'() {
		setup: 'a stream whose calendar opens with a name that is not the BEGIN delimiter'
		String smuggled = "PRODID:-//Mallory//EN\r\nVERSION:2.0\r\nBEGIN:VEVENT\r\nUID:2\r\n" +
				"DTSTAMP:20240101T000000Z\r\nSUMMARY:smuggled\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"
		String preceding = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\nEND:VCALENDAR\r\n"
		String input = (precededByCalendar ? preceding : '') + "$opener:VCALENDAR\r\n" + smuggled

		when: 'the calendar is parsed in strict mode'
		new CalendarBuilder().build(new StringReader(input))

		then: 'the line does not open a calendar, so the calendar that follows it is not the one that is read'
		ParserException e = thrown()
		e.message.endsWith("Expected [BEGIN], read [$opener]")

		where:
		opener              | precededByCalendar
		'XBEGINX'           | false
		'BEGINNING'         | false
		'X-COMMENT'         | true
		'GARBAGE'           | true
		'\uFEFFX-COMMENT'   | true
	}

	def 'verify every calendar of a stream opens with its delimiter however it is written'() {
		setup: 'two calendars whose delimiters are named as RFC 5545 section 3.1 allows, each after a BOM or not'
		String input = "$firstOpener:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"END:VCALENDAR\r\n$secondOpener:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\n" +
				"VERSION:2.0\r\nBEGIN:VEVENT\r\nUID:2\r\nDTSTAMP:20240101T000000Z\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed in strict mode'
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))

		then: 'both calendars are read, and the builder returns the last of them'
		calendar.getComponents().size() == 1
		calendar.getComponents()[0].name == 'VEVENT'

		where:
		firstOpener                 | secondOpener
		'BEGIN'                     | 'BEGIN'
		'BEGIN '                    | 'BEGIN '
		'begin'                     | 'begin'
		'\uFEFFBEGIN'               | 'BEGIN'
		'\u00EF\u00BB\u00BFBEGIN'    | 'BEGIN'
		'BEGIN'                     | '\uFEFFBEGIN'
		'\uFEFFBEGIN'               | '\uFEFFBEGIN'
		'\u00EF\u00BB\u00BFBEGIN'    | '\u00EF\u00BB\u00BFBEGIN'
		'\u010F\u00BB\u017CBEGIN'    | '\u010F\u00BB\u017CBEGIN'
		'\u043F\u00BB\u0457BEGIN'    | '\u043F\u00BB\u0457BEGIN'
		'\u03BF\u00BB\u038FBEGIN'    | '\u03BF\u00BB\u038FBEGIN'
		'\u010F\u0165\u017CBEGIN'    | '\u010F\u0165\u017CBEGIN'
		'\u00B4\u2557\u2510BEGIN'    | '\u00B4\u2557\u2510BEGIN'
	}

	def 'verify a quoted string is not parsed as a property name'() {
		setup: 'a content line whose name is a quoted string, which the tokeniser unescapes (\\r\\n -> CR LF)'
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\nDTSTART:20240101T100000Z\r\n" +
				"$contentLine\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed in strict mode'
		new CalendarBuilder().build(new StringReader(input))

		then: 'the line is rejected like any other line that does not start with a name'
		ParserException e = thrown()
		e.message.endsWith('Invalid property name')

		where:
		contentLine << [
				'"X-A:1\\r\\nATTENDEE:mailto:mallory@example.com\\r\\nX-B":2',
				'"ATTENDEE;CN=Mallory":mailto:mallory@example.com'
		]
	}

	def 'verify a content line without a value separator does not consume the next line'() {
		setup: 'a content line that ends before its ":" value separator, followed by an ATTENDEE'
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\nDTSTART:20240101T100000Z\r\n" +
				"$contentLine\r\nATTENDEE:mailto:mallory@example.com\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed in strict mode'
		new CalendarBuilder().build(new StringReader(input))

		then: 'the line is rejected rather than taking in the ATTENDEE below it'
		ParserException e = thrown()
		e.message.endsWith('Expected [:], read [10]')

		where:
		contentLine << [
				'SUMMARY;X-TEST=junk',
				'SUMMARY;X-TEST="junk',
				'SUMMARY;X-TEST=junk;X-OTHER=x',
				'SUMMARY;X-TEST=',
				'X-FOO'
		]
	}

	def 'verify a parameter value still spans content lines in relaxed mode'() {
		setup:
		CompatibilityHints.setHintEnabled(KEY_RELAXED_PARSING, true)
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\nDTSTART:20240101T100000Z\r\n" +
				"SUMMARY;X-TITLE=line one\r\nline two:text\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed with relaxed parsing enabled'
		def event = new CalendarBuilder().build(new StringReader(input)).getComponents()[0]

		then: 'the raw line break is read as part of the parameter value, as it always has been'
		event.getRequiredProperty('SUMMARY').getRequiredParameter('X-TITLE').value == 'line one\nline two'
		event.getRequiredProperty('SUMMARY').value == 'text'

		cleanup:
		CompatibilityHints.clearHintEnabled(KEY_RELAXED_PARSING)
	}

	def 'verify a quoted property name is not written out as a different property in relaxed mode'() {
		setup:
		CompatibilityHints.setHintEnabled(KEY_RELAXED_PARSING, true)
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\nDTSTART:20240101T100000Z\r\n" +
				"\"ATTENDEE;CN=Mallory\":mailto:mallory@example.com\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed and its output parsed again'
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))
		Calendar reparsed = new CalendarBuilder().build(new StringReader(calendar.toString()))

		then: 'no ATTENDEE appears in the output that was not in the parsed calendar'
		calendar.getComponents()[0].getProperties('ATTENDEE').isEmpty()
		reparsed.getComponents()[0].getProperties('ATTENDEE').isEmpty()

		cleanup:
		CompatibilityHints.clearHintEnabled(KEY_RELAXED_PARSING)
	}
	def 'verify a line starting with a quoted string is dropped whole in relaxed mode'() {
		setup:
		CompatibilityHints.setHintEnabled(KEY_RELAXED_PARSING, true)
		String input = "BEGIN:VCALENDAR\r\nPRODID:-//Ben Fortuna//iCal4j 1.0//EN\r\nVERSION:2.0\r\n" +
				"BEGIN:VEVENT\r\nUID:1\r\nDTSTAMP:20240101T000000Z\r\nDTSTART:20240101T100000Z\r\n" +
				"$contentLine\r\nSUMMARY:kept\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n"

		when: 'the calendar is parsed'
		Calendar calendar = new CalendarBuilder().build(new StringReader(input))

		then: 'no property comes from the text after the quoted name, and the next line is still read'
		def names = calendar.getComponents()[0].getProperties().collect { it.name }
		names.sort() == ['DTSTAMP', 'DTSTART', 'SUMMARY', 'UID']

		cleanup:
		CompatibilityHints.clearHintEnabled(KEY_RELAXED_PARSING)

		where:
		contentLine << [
				'"ATTENDEE;CN=Mallory":mailto:m@example.test',
				'"X-Q";CN=x:val',
				'"X-Q":ATTENDEE;CN=Mallory:mailto:m@example.test',
				'"X-Q":hello world'
		]
	}
}
