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
package net.fortuna.ical4j.model

import net.fortuna.ical4j.transform.recurrence.Frequency
import net.fortuna.ical4j.util.CompatibilityHints
import spock.lang.Specification
import spock.lang.Timeout
import spock.lang.Unroll

import java.time.*
import java.time.temporal.ChronoField
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.stream.Collectors

import static java.lang.String.format
import static net.fortuna.ical4j.model.WeekDay.*

class RecurSpec extends Specification {

    def setupSpec() {
        System.setProperty 'net.fortuna.ical4j.timezone.date.floating', 'true'
    }

    def cleanupSpec() {
        System.clearProperty 'net.fortuna.ical4j.timezone.date.floating'
        CompatibilityHints.clearHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING)
    }

    @Unroll
    def 'duplicate candidates do not consume count positions: #repeated'() {
        given:
        def seed = OffsetDateTime.parse('2008-01-15T09:00:00Z')
        def end = seed.plusYears(20)
        def expected = new Recur<OffsetDateTime>("${canonical};COUNT=12").getDates(seed, end)
        def recur = new Recur<OffsetDateTime>("${repeated};COUNT=12")

        expect:
        expected.size() == 12
        recur.getDates(seed, end) == expected
        recur.getNextDate(seed, expected[-2]) == expected.last()
        recur.getNextDate(seed, expected.last()) == null

        where:
        canonical                                      | repeated
        'FREQ=WEEKLY;BYDAY=TU,TH'                       | 'FREQ=WEEKLY;BYDAY=TU,TH,TU'
        'FREQ=MONTHLY;BYDAY=TU'                         | 'FREQ=MONTHLY;BYDAY=TU,1TU'
        'FREQ=MONTHLY;BYMONTHDAY=1,15'                   | 'FREQ=MONTHLY;BYMONTHDAY=1,1,15'
        'FREQ=YEARLY;BYMONTH=1,2'                       | 'FREQ=YEARLY;BYMONTH=1,1,2'
        'FREQ=YEARLY;BYWEEKNO=3;BYDAY=TU'               | 'FREQ=YEARLY;BYWEEKNO=3,3;BYDAY=TU'
        'FREQ=YEARLY;BYYEARDAY=15,16'                   | 'FREQ=YEARLY;BYYEARDAY=15,15,16'
        'FREQ=DAILY;BYHOUR=9,10'                        | 'FREQ=DAILY;BYHOUR=9,9,10'
        'FREQ=HOURLY;BYMINUTE=0,15'                     | 'FREQ=HOURLY;BYMINUTE=0,0,15'
        'FREQ=MINUTELY;BYSECOND=0,15'                   | 'FREQ=MINUTELY;BYSECOND=0,0,15'
        'FREQ=WEEKLY;BYDAY=TU,TH;BYSETPOS=2'            | 'FREQ=WEEKLY;BYDAY=TU,TH,TU;BYSETPOS=2'
        'FREQ=WEEKLY;BYDAY=TU,TH;BYSETPOS=-2'           | 'FREQ=WEEKLY;BYDAY=TU,TH,TH;BYSETPOS=-2'
        'FREQ=WEEKLY;BYDAY=TU,TH;BYSETPOS=1,2'          | 'FREQ=WEEKLY;BYDAY=TU,TH;BYSETPOS=1,1,2'
        'FREQ=WEEKLY;BYDAY=TU,TH;BYSETPOS=1'            | 'FREQ=WEEKLY;BYDAY=TU,TH;BYSETPOS=1,-2'
    }

    @Unroll
    def 'verify recurrence rule: #rule'() {
        setup: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule					                                                                | start			    | end
        'FREQ=WEEKLY;BYDAY=MO'	                                                                | '20110101T000000'	| '20110201T000000'
        'FREQ=DAILY;INTERVAL=14;WKST=MO;BYMONTH=10,12'                                          | '20181011'	    | '20181231'
        'FREQ=WEEKLY;BYDAY=MO,TH,FR,SA,SU;BYHOUR=11;BYMINUTE=5'                                 | '20160325T110500'	| '20160329T121000'
        'FREQ=WEEKLY;INTERVAL=1;BYDAY=FR;WKST=MO;UNTIL=20170127T003000'	                        | '20160727T003000'	| '20170127T003000'
        'FREQ=WEEKLY;WKST=MO;BYDAY=SU;BYHOUR=0;BYMINUTE=0'	                                    | '20181020T000000'	| '20181120T000000'
        'FREQ=DAILY;BYMONTH=1'	                                                                | '20000101'	    | '20000201'
        'FREQ=MONTHLY;WKST=MO;INTERVAL=1;BYMONTH=2,3,9,10;BYMONTHDAY=28,29,30,31;BYSETPOS=-1'	| '20150101'	    | '20170101'
        'FREQ=DAILY;UNTIL=20130906'                                                             | '20130831'        | '20200110'
//		'FREQ=WEEKLY;UNTIL=20190225;INTERVAL=2;BYDAY=MO'	| Value.DATE	| '20181216'	| '20190225'	| ['20181217', '20181231', '20190114', '20190128', '20190211', '20190225']
//        'FREQ=DAILY;UNTIL=20130906' | Value.DATE_TIME    | '20130831T170001'    | '20200110T133320'    | []
        'FREQ=MONTHLY;COUNT=10;INTERVAL=1;BYDAY=-1FR'                                           | '20250131' | '20260131'
        'FREQ=MONTHLY;COUNT=10;INTERVAL=1;BYDAY=-1FR'                                           | '20250131T020000' | '20260131T020000'
        'FREQ=DAILY;BYMONTH=1;BYMONTHDAY=-2'                                                    | '20260101'        | '20261231'
        // BYMONTH limits the days BYDAY expands to in a WEEKLY rule, not the weeks (RFC 5545 3.3.10)
        'FREQ=WEEKLY;BYMONTH=8;BYDAY=MO;WKST=WE'                                                | '20260101T090000' | '20261231T090000'
        'FREQ=WEEKLY;BYMONTH=6;BYDAY=MO,WE,SA'                                                  | '19991230T090000' | '20000801T000000'
        // BYDAY limits an HOURLY or MINUTELY rule that also has BYMONTH (RFC 5545 3.3.10)
        'FREQ=HOURLY;INTERVAL=6;BYMONTH=6;BYDAY=SU'                                             | '20000618T000000' | '20000626T000000'
        'FREQ=MINUTELY;INTERVAL=30;BYMONTH=6;BYDAY=SU;BYHOUR=9'                                 | '20000618T090000' | '20000626T000000'
        // the days between two Sundays are more increments than the search steps through one at a time
        'FREQ=MINUTELY;BYMONTH=6;BYDAY=SU;BYHOUR=9;BYMINUTE=0'                                  | '20000618T090000' | '20000710T000000'
        'FREQ=SECONDLY;INTERVAL=60;BYMONTH=6;BYDAY=SU;BYHOUR=9;BYMINUTE=0'                      | '20000618T090000' | '20000710T000000'
        'FREQ=HOURLY;INTERVAL=1;BYMONTH=6;BYDAY=SU;BYHOUR=9;BYMINUTE=0'                         | '20000618T090000' | '20000710T000000'
        // BYMONTHDAY and BYYEARDAY can also exclude more increments than the search steps through
        'FREQ=MINUTELY;INTERVAL=15;BYMONTHDAY=13'                                               | '20260101T090500' | '20260201T000000'
        'FREQ=MINUTELY;INTERVAL=30;BYMONTHDAY=-1'                                               | '20260101T090000' | '20260201T000000'
        'FREQ=HOURLY;BYYEARDAY=100'                                                             | '20260101T090000' | '20270101T000000'
        'FREQ=HOURLY;INTERVAL=5;BYYEARDAY=-1'                                                   | '20260101T090000' | '20270101T000000'
        'FREQ=HOURLY;INTERVAL=6;BYYEARDAY=366'                                                  | '20250101T000000' | '20290101T000000'

        expected << [
                ['20110103T000000', '20110110T000000', '20110117T000000', '20110124T000000', '20110131T000000'],
                ['20181011', '20181025', '20181206', '20181220'],
                ['20160325T110500', '20160326T110500', '20160327T110500', '20160328T110500'],
                ['20160729T003000',
                 '20160805T003000',
                 '20160812T003000',
                 '20160819T003000',
                 '20160826T003000',
                 '20160902T003000',
                 '20160909T003000',
                 '20160916T003000',
                 '20160923T003000',
                 '20160930T003000',
                 '20161007T003000',
                 '20161014T003000',
                 '20161021T003000',
                 '20161028T003000',
                 '20161104T003000',
                 '20161111T003000',
                 '20161118T003000',
                 '20161125T003000',
                 '20161202T003000',
                 '20161209T003000',
                 '20161216T003000',
                 '20161223T003000',
                 '20161230T003000',
                 '20170106T003000',
                 '20170113T003000',
                 '20170120T003000',
                 '20170127T003000'],
                ['20181021T000000', '20181028T000000', '20181104T000000', '20181111T000000', '20181118T000000'],
                (1..31).collect { format("200001%02d", it)},
                ['20150228', '20150331', '20150930', '20151031', '20160229', '20160331', '20160930', '20161031'],
                ['20130831', '20130901', '20130902', '20130903', '20130904', '20130905', '20130906'],
                ['20250131', '20250228','20250328', '20250425', '20250530', '20250627', '20250725', '20250829', '20250926', '20251031'],
                ['20250131T020000', '20250228T020000','20250328T020000', '20250425T020000', '20250530T020000',
                        '20250627T020000', '20250725T020000', '20250829T020000', '20250926T020000', '20251031T020000'],
                ['20260130'],
                ['20260803T090000', '20260810T090000', '20260817T090000', '20260824T090000', '20260831T090000'],
                ['20000603T090000', '20000605T090000', '20000607T090000', '20000610T090000', '20000612T090000',
                 '20000614T090000', '20000617T090000', '20000619T090000', '20000621T090000', '20000624T090000',
                 '20000626T090000', '20000628T090000'],
                ['20000618T000000', '20000618T060000', '20000618T120000', '20000618T180000',
                 '20000625T000000', '20000625T060000', '20000625T120000', '20000625T180000'],
                ['20000618T090000', '20000618T093000', '20000625T090000', '20000625T093000'],
                ['20000618T090000', '20000625T090000'],
                ['20000618T090000', '20000625T090000'],
                ['20000618T090000', '20000625T090000'],
                (0..95).collect { format('20260113T%02d%02d00', it.intdiv(4), it % 4 * 15 + 5) },
                (0..47).collect { format('20260131T%02d%02d00', it.intdiv(2), it % 2 * 30) },
                (0..23).collect { format('20260410T%02d0000', it) },
                ['20261231T030000', '20261231T080000', '20261231T130000', '20261231T180000', '20261231T230000'],
                ['20281231T000000', '20281231T060000', '20281231T120000', '20281231T180000']
        ]
    }

    @Unroll
    def 'verify byweekno recurrence rules without byday: #rule wkst: #wkst'() {
        setup: 'parse recurrence rule'
        def recur = new Recur("FREQ=YEARLY;BYWEEKNO=$rule;WKST=$wkst")
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule          | wkst | start      | end        || expected
        '1,52'        | 'MO' | '20110108' | '20131231' || ['20110108', '20111231', '20120107', '20121229', '20130105', '20131228']
        // If WKST is Wed, then we'll have 53 weeks in 2011.
        '1,52,53'     | 'WE' | '20110101' | '20131231' || ['20110101', '20111224', '20111231', '20120107', '20121229', '20130105', '20131228']
        '2,52,53'     | 'WE' | '20110108' | '20131231' || ['20110108', '20111224', '20111231', '20120114', '20121229', '20130112', '20131228']
        '-52,-1'      | 'MO' | '20110108' | '20131231' || ['20110108', '20111231', '20120107', '20121229', '20130105', '20131228']
        '-53,-2,-1'   | 'WE' | '20110101' | '20131231' || ['20110101', '20111224', '20111231', '20121222', '20121229', '20131221', '20131228']
        '-52,-2,-1'  | 'WE' | '20110108' | '20131231' || ['20110108', '20111224', '20111231', '20120107', '20121222', '20121229', '20130105', '20131221', '20131228']
    }

    @Unroll
    def 'verify byweekno recurrence rules: #rule wkst: #wkst byday: #byday'() {
        setup: 'parse recurrence rule'
        def recur = new Recur("FREQ=YEARLY;BYWEEKNO=$rule;WKST=$wkst;BYDAY=$byday")
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule          | wkst | byday   | start      | end        || expected
        '2,52,53'     | 'MO' | 'MO,TH' | '20110110' | '20131231' || ['20110110', '20110113', '20111226', '20111229', '20120109', '20120112', '20121224', '20121227', '20130107', '20130110', '20131223', '20131226']
        // If WKST is Wed, then we'll have 53 weeks in 2011.
        '2,52,53'     | 'WE' | 'TH,MO' | '20110106' | '20131231' || ['20110106', '20110110', '20111222', '20111226', '20111229', '20120102', '20120112', '20120116', '20121227', '20121231', '20130110', '20130114', '20131226', '20131230']
    }

    @Unroll
    def 'verify byweekno recurrence rules limited by bymonth: #rule'() {
        setup: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect: 'each year gives its own week, once'
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule                                               | start      | end        || expected
        'FREQ=YEARLY;BYMONTH=12;BYWEEKNO=-1;BYDAY=MO'      | '20070702' | '20101231' || ['20071224', '20081222', '20091228', '20101227']
        'FREQ=YEARLY;BYMONTH=9,10,12;BYWEEKNO=-1;BYDAY=MO' | '20070702' | '20101231' || ['20071224', '20081222', '20091228', '20101227']
        // the Monday of week 1 is in December when week 1 starts before the year does
        'FREQ=YEARLY;BYMONTH=1,12;BYWEEKNO=1;BYDAY=MO'     | '20070702' | '20121231' || ['20071231', '20081229', '20100104', '20110103', '20120102', '20121231']
    }

    @Unroll
    def 'verify monthly bymonthday recurrence rules: #rule #year'() {
        setup: 'parse recurrence rule'
        def recur = new Recur("FREQ=MONTHLY;BYMONTHDAY=$rule")
        def startDate = TemporalAdapter.parse("${year}${start}").temporal
        def endDate = TemporalAdapter.parse("${year}${end}").temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse("${year}${it}").temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule			          | year   | start  | end    || expected
        '2,29,30,31'	          | '2011' | '0101' | '0503' || ['0102', '0129', '0130', '0131', '0202', '0302', '0329', '0330', '0331', '0402', '0429', '0430', '0502']
        '2,29,30,31'              | '2012' | '0101' | '0503' || ['0102', '0129', '0130', '0131', '0202', '0229', '0302', '0329', '0330', '0331', '0402', '0429', '0430', '0502']
        '-2,-29,-30,-31'          | '2011' | '0101' | '0503' || ['0101', '0102', '0103', '0130', '0227', '0301', '0302', '0303', '0330', '0401', '0402', '0429', '0501', '0502', '0503']
        '-2,-29,-30,-31'          | '2012' | '0101' | '0503' || ['0101', '0102', '0103', '0130', '0201', '0228', '0301', '0302', '0303', '0330', '0401', '0402', '0429', '0501', '0502', '0503']
        '-1'                      | '2020' | '0131' | '0531' || ['0131', '0229', '0331', '0430', '0531']
        '-1'                      | '2019' | '0131' | '0531' || ['0131', '0228', '0331', '0430', '0531']
        '28,29,30,31;BYSETPOS=-1' | '2020' | '0131' | '0531' || ['0131', '0229', '0331', '0430', '0531']
        '28,29,30,31;BYSETPOS=-1' | '2019' | '0131' | '0531' || ['0131', '0228', '0331', '0430', '0531']
        '31'                      | '2020' | '0131' | '0531' || ['0131', '0331', '0531']
    }

    @Unroll
    def 'verify yearly bymonthday recurrence rules: #rule #start'() {
        setup: 'parse recurrence rule'
        def recur = new Recur("FREQ=YEARLY;BYMONTHDAY=$rule")
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule          | start      | end        || expected
        '2,-1'        | '20111101' | '20120301' || ['20111102', '20111130', '20111202', '20111231', '20120102', '20120131', '20120202', '20120229']
        '31'          | '20120201' | '20120901' || ['20120331', '20120531', '20120731', '20120831']
        '13;BYDAY=FR' | '20260101' | '20261231' || ['20260213', '20260313', '20261113']
    }

    @Unroll
    def 'verify BYDAY offsets that limit BYMONTHDAY or BYYEARDAY: #rule'() {
        setup: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse('20260101').temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule                                                      | end        || expected
        'FREQ=MONTHLY;BYDAY=2TU;BYMONTHDAY=8,9,10,11,12,13,14'    | '20260430' || ['20260113', '20260210', '20260310', '20260414']
        'FREQ=MONTHLY;BYDAY=2FR;BYMONTHDAY=13'                    | '20261231' || ['20260213', '20260313', '20261113']
        'FREQ=MONTHLY;BYDAY=-1FR;BYMONTHDAY=25,26,27'             | '20260701' || ['20260227', '20260327', '20260626']
        // the offset counts the days of the month, not the days that BYMONTHDAY leaves
        'FREQ=MONTHLY;BYDAY=2FR;BYMONTHDAY=1,2,9,16'              | '20261231' || ['20260109', '20261009']
        'FREQ=MONTHLY;BYDAY=2FR,SU;BYMONTHDAY=1,13'               | '20260401' || ['20260201', '20260213', '20260301', '20260313']
        // the offset is within the month if BYMONTH is present, otherwise within the year
        'FREQ=YEARLY;BYMONTH=2,3,11;BYDAY=2FR;BYMONTHDAY=13'      | '20261231' || ['20260213', '20260313', '20261113']
        'FREQ=YEARLY;BYDAY=2FR;BYMONTHDAY=9,13'                   | '20261231' || ['20260109']
        'FREQ=YEARLY;BYDAY=-1FR;BYMONTHDAY=25,30'                 | '20261231' || ['20261225']
        'FREQ=YEARLY;BYMONTH=5;BYDAY=3MO;BYYEARDAY=135,138,139'   | '20261231' || ['20260518']
        'FREQ=YEARLY;BYDAY=20MO;BYYEARDAY=135,138,139'            | '20261231' || ['20260518']
    }

    @Unroll
    def 'verify BYMONTHDAY limits BYYEARDAY and BYWEEKNO: #rule'() {
        setup: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse('20260101').temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule                                                      | end        || expected
        // day 60 is 1 March, or 29 February in a leap year
        'FREQ=YEARLY;BYYEARDAY=60;BYMONTHDAY=1,30'                | '20291231' || ['20260301', '20270301', '20290301']
        'FREQ=YEARLY;BYYEARDAY=60;BYMONTHDAY=-1'                  | '20291231' || ['20280229']
        'FREQ=YEARLY;BYYEARDAY=1,-1;BYMONTHDAY=1,-1'              | '20271231' || ['20260101', '20261231', '20270101', '20271231']
        'FREQ=YEARLY;BYYEARDAY=1,13,44;BYMONTHDAY=13;BYDAY=FR'    | '20271231' || ['20260213']
        'FREQ=YEARLY;BYMONTH=1;BYYEARDAY=1,60;BYMONTHDAY=1'       | '20271231' || ['20260101', '20270101']
        // week 20 is 11 to 17 May 2026, 17 to 23 May 2027 and 15 to 21 May 2028
        'FREQ=YEARLY;BYWEEKNO=20;BYMONTHDAY=16'                   | '20281231' || ['20260516', '20280516']
        'FREQ=YEARLY;BYWEEKNO=20;BYMONTHDAY=1,17'                 | '20281231' || ['20260517', '20270517', '20280517']
        'FREQ=YEARLY;BYWEEKNO=20;BYMONTHDAY=16,17;BYDAY=SA,WE'    | '20281231' || ['20260516', '20280517']
        // week 53 of 2026 ends on 3 January 2027
        'FREQ=YEARLY;BYWEEKNO=53;BYMONTHDAY=1,31'                 | '20281231' || ['20261231', '20270101']
    }

    @Unroll
    def 'verify byyearday recurrence rules: #rule'() {
        setup: 'parse recurrence rule'
        def recur = new Recur("FREQ=YEARLY;BYYEARDAY=$rule")
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule			| start			| end			|| expected
        '2,365,366'		| '20110101'	| '20131231'	|| ['20110102', '20111231', '20120102', '20121230', '20121231', '20130102', '20131231']
        '-1,-365,-366'	| '20110101'	| '20131231'	|| ['20110101', '20111231', '20120101', '20120102', '20121231', '20130101', '20131231']
        '2,32'			| '20110101'	| '20131231'	|| ['20110102', '20110201', '20120102', '20120201', '20130102', '20130201']
    }

    @Unroll
    def 'verify recurrence rule in different locales: #rule'() {
        setup: 'override platform default locale'
        def originalLocale = Locale.default
        Locale.default = Locale.FRANCE

        and: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        cleanup:
        Locale.default = originalLocale

        where:
        rule					| start			| end			| expected
        'FREQ=WEEKLY;BYDAY=MO'	| '20110101'	| '20110201'	| ['20110103', '20110110', '20110117', '20110124', '20110131']
    }

    @Unroll
    def 'verify recurrence rule in different system timezones: #systemTimezone'() {
        setup: 'override platform default timezone'
        def originalTimezone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(TimeZone.getTimeZone(systemTimezone))

        and: 'parse recurrence rule'
        def recur = new Recur(rule)
        def berlin = TimeZoneRegistry.getGlobalZoneId("Europe/Berlin")
        def startDate = TemporalAdapter.parse(start, berlin).temporal
        def endDate = TemporalAdapter.parse(end, berlin).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it, berlin).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        cleanup:
        java.util.TimeZone.setDefault(originalTimezone)

        where:
        systemTimezone			| rule															| start				| end				| expected
        'Europe/Berlin'			| 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA,SU;BYHOUR=0;BYMINUTE=5'	| '20161029T000000'	| '20161102T000000'	| ['20161029T000500', '20161030T000500', '20161031T000500', '20161101T000500']
        'America/Phoenix'		| 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA,SU;BYHOUR=0;BYMINUTE=5'	| '20161029T000000'	| '20161102T000000'	| ['20161029T000500', '20161030T000500', '20161031T000500', '20161101T000500']
        'America/St_Johns'		| 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA,SU;BYHOUR=0;BYMINUTE=5'	| '20161029T000000'	| '20161102T000000'	| ['20161029T000500', '20161030T000500', '20161031T000500', '20161101T000500']
        'Africa/Johannesburg'	        | 'FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA,SU;BYHOUR=0;BYMINUTE=5'	| '20161029T000000'	| '20161102T000000'	| ['20161029T000500', '20161030T000500', '20161031T000500', '20161101T000500']
        // Example from RFC5545 section 3.8.5.3
        'America/New_York'              | 'FREQ=YEARLY;BYWEEKNO=20;BYDAY=MO'                            | '19970512T090000'     | '20000512T090000'     | ['19970512T090000', '19980511T090000', '19990517T090000']
    }

    @Unroll
    def 'verify recurrence rule with a specified interval: #rule'() {
        setup: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule								| start			| end			| expected
        'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU'	| '20110102'	| '20110201'	| ['20110102', '20110116', '20110130']
        'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU'	| '20101226'	| '20110201'	| ['20101226', '20110109', '20110123']
    }

    @Unroll
    def 'verify recurrence rule with a specified WKST: #rule'() {
//		setup: 'configure floating date timezone'
//		System.setProperty('net.fortuna.ical4j.timezone.date.floating', 'true')

        setup: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        where:
        rule										| start			| end			| expected
        'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU;WKST=SU'	| '20110101'	| '20110201'	| ['20110109', '20110123']
        'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU,MO;WKST=MO'			| '20110306'	| '20110313'	| ['20110306']
        'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU,MO;WKST=SU'			| '20110306'	| '20110313'	| ['20110306', '20110307']
    }

    @Unroll
    def 'verify recurrence rule in different locales with a specified interval: #rule'() {
        setup: 'override platform default locale'
        def originalLocale = Locale.default
        Locale.default = Locale.FRANCE

        and: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        cleanup:
        Locale.default = originalLocale

        where:
        rule								| start			| end			| expected
        'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU'	| '20110101'	| '20110201'	| ['20110102', '20110116', '20110130']
    }

    @Unroll
    def 'verify default WKST is MO regardless of locale: #locale'() {
        setup: 'override platform default locale'
        def originalLocale = Locale.default
        Locale.default = locale

        and: 'parse recurrence rule'
        def recur = new Recur(rule)
        def startDate = TemporalAdapter.parse(start).temporal
        def endDate = TemporalAdapter.parse(end).temporal
        def expectedDates = []
        expected.each {
            expectedDates << TemporalAdapter.parse(it).temporal
        }

        expect:
        recur.getDates(startDate, endDate) == expectedDates

        cleanup:
        Locale.default = originalLocale

        where:
        locale							| rule										| start				| end				| expected
        // Example from RFC5545 section 3.8.5.3, with the default WKST=MO
        Locale.US						| 'FREQ=WEEKLY;INTERVAL=2;COUNT=4;BYDAY=TU,SU'	| '19970805T090000'	| '19971231T090000'	| ['19970805T090000', '19970810T090000', '19970819T090000', '19970824T090000']
        Locale.forLanguageTag('ar-EG')	| 'FREQ=WEEKLY;INTERVAL=2;COUNT=4;BYDAY=TU,SU'	| '19970805T090000'	| '19971231T090000'	| ['19970805T090000', '19970810T090000', '19970819T090000', '19970824T090000']
        Locale.US						| 'FREQ=WEEKLY;INTERVAL=2;BYDAY=SU,MO'		| '20110307'		| '20110331'		| ['20110307', '20110313', '20110321', '20110327']
    }

    def 'verify no-args constructor has no side-effects'() {
        expect:
        new Recur(frequency: Frequency.WEEKLY) as String == 'FREQ=WEEKLY'
        new Recur(frequency: Frequency.MONTHLY, interval: 3) as String == 'FREQ=MONTHLY;INTERVAL=3'
    }

    def 'verify behaviour when parsing unexpected rule parts'() {
        when:
        new Recur('X-BYMILLISECOND=300')

        then:
        thrown(IllegalArgumentException)
    }

    def 'verify relaxed behaviour when parsing unexpected rule parts'() {
        setup:
        CompatibilityHints.setHintEnabled(CompatibilityHints.KEY_RELAXED_PARSING, true)

        when:
        Recur recur = ['FREQ=WEEKLY;X-BYMILLISECOND=300']

        then:
        recur.experimentalValues['X-BYMILLISECOND'] == '300'
    }

    def 'verify recur value string parsing'() {
        setup: 'parse recurrence rule'
        Recur recur = [rule]

        expect:
        recur as String == parsedString

        where:
        rule							                                    | parsedString
        'FREQ=WEEKLY;BYDAY=;INTERVAL=1'	                                    | 'FREQ=WEEKLY;INTERVAL=1'
        'RSCALE=CHINESE;FREQ=YEARLY'	                                    | 'RSCALE=CHINESE;FREQ=YEARLY'
        'RSCALE=ETHIOPIC;FREQ=MONTHLY;BYMONTH=13'	                        | 'RSCALE=ETHIOPIC;FREQ=MONTHLY;BYMONTH=13'
        'RSCALE=HEBREW;FREQ=YEARLY;BYMONTH=5L;BYMONTHDAY=8;SKIP=FORWARD'	| 'RSCALE=HEBREW;FREQ=YEARLY;BYMONTH=5L;BYMONTHDAY=8;SKIP=FORWARD'
        'RSCALE=GREGORIAN;FREQ=YEARLY;SKIP=FORWARD'	                        | 'RSCALE=GREGORIAN;FREQ=YEARLY;SKIP=FORWARD'
    }

    def 'test recur rule builder'() {
        given: 'a rule builder'
        Recur.Builder builder = []

        when: 'populated'
        def until = TemporalAdapter.parse('20050307').temporal

        Recur recurDaily = builder.frequency(Frequency.DAILY).until(until)
                .dayList(MO, TU, WE, TH, FR)
                .interval(1).weekStartDay(MO).build()

        then: 'result is as expected'
        recurDaily as String == "FREQ=DAILY;WKST=MO;UNTIL=20050307;INTERVAL=1;BYDAY=MO,TU,WE,TH,FR"

        and: 'a new builder based on the recur generates the same definition'
        new Recur.Builder(recurDaily).build() == recurDaily
    }

    def 'test Recur.getNextDate() with different recurrence rules'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = [rule]

        expect: 'recur.getNextDate() returns the expected value'
        TemporalAdapter<LocalDateTime> next = [recur.getNextDate(TemporalAdapter.parse(seed).temporal, TemporalAdapter.parse(start).temporal)]
        next as String == expectedDate

        where:
        rule	                                                    | seed	            | start	            | expectedDate
        'FREQ=MONTHLY;COUNT=100;INTERVAL=1'	                        | '20180329T025959'	| '20170729T030000'	| '20180329T025959'
        'FREQ=WEEKLY;UNTIL=20260714T063000;INTERVAL=1;BYDAY=FR,SA'	| '20250323T111500'	| '20250325T111500'	| '20250328T111500'
        'FREQ=WEEKLY;BYMONTH=8;BYDAY=MO;WKST=WE'	                | '20260101T090000'	| '20260701T090000'	| '20260803T090000'
        'FREQ=YEARLY;BYMONTHDAY=29'	                                | '20200229T000000'	| '20200229T000000'	| '20200329T000000'
        'FREQ=HOURLY;INTERVAL=6;BYMONTH=6;BYDAY=SU'	                | '20000618T000000'	| '20000618T010000'	| '20000618T060000'
        'FREQ=MINUTELY;BYMONTH=6;BYDAY=SU;BYHOUR=9;BYMINUTE=0'	    | '20000618T090000'	| '20000618T090000'	| '20000625T090000'
        'FREQ=SECONDLY;INTERVAL=60;BYMONTH=6;BYDAY=SU;BYHOUR=9;BYMINUTE=0'	| '20000618T090000'	| '20000618T090000'	| '20000625T090000'
        'FREQ=MINUTELY;INTERVAL=15;BYMONTHDAY=13'	                | '20260101T090500'	| '20260101T090500'	| '20260113T000500'
        'FREQ=SECONDLY;BYMONTHDAY=-1'	                            | '20240201T090000'	| '20240201T090000'	| '20240229T000000'
        'FREQ=HOURLY;BYYEARDAY=-1'	                                | '20260101T090000'	| '20260101T090000'	| '20261231T000000'
    }

    @Unroll
    def 'test SECONDLY rule finds minutes more than maxincrementcount away: #rule'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = [rule]
        def start = (LocalDateTime) TemporalAdapter.parse(seed).temporal
        def dates = expected.collect { TemporalAdapter.parse(it).temporal }

        expect: 'the minutes are found'
        recur.getDates(start, start, start.plusYears(5), dates.size()) == dates
        recur.getNextDate(start, start) == dates.find { it != start }

        where:
        rule                                                                | seed              | expected
        'FREQ=SECONDLY;BYMINUTE=30'                                         | '20260101T090000' | ['20260101T093000', '20260101T093001']
        'FREQ=SECONDLY;INTERVAL=20;BYMINUTE=0,50'                           | '20260101T090040' | ['20260101T090040', '20260101T095000', '20260101T095020']
        'FREQ=SECONDLY;BYHOUR=9;BYMINUTE=30;BYSECOND=15'                    | '20260101T093015' | ['20260101T093015', '20260102T093015']
        'FREQ=SECONDLY;BYMONTH=2;BYMONTHDAY=29;BYHOUR=9;BYMINUTE=30'        | '20260101T090000' | ['20280229T093000', '20280229T093001']
    }

    @Timeout(5)
    def 'test SECONDLY rule whose interval never reaches BYMINUTE has no dates'() {
        given: 'a rule for 30 minutes past the hour whose increments stay on the hour'
        Recur<LocalDateTime> recur = ['FREQ=SECONDLY;INTERVAL=3600;BYMINUTE=30']
        def seed = LocalDateTime.of(2026, 1, 1, 9, 0)

        expect: 'the search ends without a date'
        recur.getDates(seed, seed.plusYears(5)) == []
        recur.getNextDate(seed, seed) == null
    }

    @Unroll
    def 'test sub-daily rule with no matching day has no dates: #rule'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = [rule]
        def seed = LocalDateTime.of(2026, 1, 1, 9, 0)

        expect: 'the search ends without a date'
        recur.getDates(seed, seed.plusYears(5)) == []
        recur.getNextDate(seed, seed) == null

        where:
        rule << ['FREQ=HOURLY;BYMONTH=2;BYMONTHDAY=31', 'FREQ=SECONDLY;BYMONTH=6;BYYEARDAY=1']
    }

    @Unroll
    def 'test sub-daily rule finds the day after a DST gap at midnight: #rule'() {
        given: 'a seed the day before clocks go forward at midnight on Sunday 4 November'
        ZoneId zoneId = ZoneId.of('America/Sao_Paulo')
        ZonedDateTime seed = ZonedDateTime.of(2018, 11, 3, 12, 0, 0, 0, zoneId)

        expect: 'the first hour of Monday is not skipped'
        new Recur<ZonedDateTime>(rule).getNextDate(seed, seed) == ZonedDateTime.of(2018, 11, 5, 0, 0, 0, 0, zoneId)

        where:
        rule << ['FREQ=HOURLY;BYDAY=MO', 'FREQ=HOURLY;BYMONTHDAY=5']
    }

    @Timeout(5)
    def 'test sub-daily rule finds an hour after a 30 minute DST overlap'() {
        given: 'a rule for an hour after clocks go back from 2:00 to 1:30 on 5 April'
        ZoneId zoneId = ZoneId.of('Australia/Lord_Howe')
        ZonedDateTime seed = ZonedDateTime.of(2015, 3, 13, 0, 0, 0, 0, zoneId)
        Recur<ZonedDateTime> recur = new Recur<>('FREQ=MINUTELY;BYMONTHDAY=5;BYHOUR=3')

        expect: 'the search does not stop at the overlap'
        recur.getNextDate(seed, seed) == ZonedDateTime.of(2015, 4, 5, 3, 0, 0, 0, zoneId)
    }

    @Unroll
    @Timeout(2)
    def 'test sub-daily rule whose interval never reaches BYHOUR ends quickly: #rule'() {
        given: 'a rule for 10:00 whose increments from 9:00 stay at 9:00 in February'
        ZoneId zoneId = ZoneId.of('Europe/Berlin')
        ZonedDateTime seed = ZonedDateTime.of(2026, 1, 1, 9, 0, 0, 0, zoneId)

        expect: 'the search ends without a date'
        new Recur<ZonedDateTime>(rule).getNextDate(seed, seed) == null

        where:
        rule << ['FREQ=HOURLY;INTERVAL=24;BYHOUR=10;BYMONTH=2;BYMONTHDAY=29;BYDAY=MO',
                 'FREQ=SECONDLY;INTERVAL=86400;BYHOUR=10;BYMONTH=2;BYMONTHDAY=29;BYDAY=MO']
    }

    @Timeout(30)
    def 'test sub-daily rule first matching after the scan budget is found with a raised maxincrementcount'() {
        given: 'a rule whose interval first meets 7:00 on a leap day Monday in 2236'
        System.setProperty(Recur.KEY_MAX_INCREMENT_COUNT, String.valueOf(10_000_000))
        def recur = new Recur<LocalDateTime>('FREQ=HOURLY;INTERVAL=11;BYHOUR=7;BYMONTH=2;BYMONTHDAY=29;BYDAY=MO')
        def seed = LocalDateTime.of(2026, 1, 1, 9, 0)

        expect: 'the increment count, not the scan budget, ends the search'
        recur.getNextDate(seed, seed) == LocalDateTime.of(2236, 2, 29, 7, 0)

        cleanup:
        System.clearProperty(Recur.KEY_MAX_INCREMENT_COUNT)
    }

    @Unroll
    def 'test DAILY rule finds days more than maxincrementcount away: #rule from #seed'() {
        given: 'a recurrence rule'
        Recur recur = [rule]
        def start = TemporalAdapter.parse(seed).temporal
        def dates = expected.collect { TemporalAdapter.parse(it).temporal }

        expect: 'the days are found'
        recur.getDates(start, start, start.plusYears(20), dates.size()) == dates
        recur.getNextDate(start, start) == dates.find { it != start }

        where:
        rule                                            | seed              | expected
        'FREQ=DAILY;BYMONTH=2;BYMONTHDAY=29'            | '20210101'        | ['20240229', '20280229', '20320229']
        'FREQ=DAILY;BYMONTH=2;BYMONTHDAY=29'            | '20240229T100000' | ['20240229T100000', '20280229T100000']
        'FREQ=DAILY;BYMONTH=2;BYMONTHDAY=29;BYHOUR=8,9' | '20210101T100000' | ['20240229T080000', '20240229T090000', '20280229T080000']
        'FREQ=DAILY;BYMONTH=6;BYMONTHDAY=13;BYDAY=FR'   | '20260101T100000' | ['20310613T100000', '20360613T100000', '20420613T100000']
        'FREQ=DAILY;INTERVAL=2;BYYEARDAY=366'           | '20210101'        | ['20241231', '20321231']
    }

    @Timeout(5)
    def 'test DAILY rule finds a distant day for a ZonedDateTime seed'() {
        given: 'a zoned seed'
        ZoneId zoneId = ZoneId.of('America/New_York')
        ZonedDateTime seed = ZonedDateTime.of(2021, 1, 1, 0, 0, 0, 0, zoneId)

        expect: 'the next leap day is found'
        new Recur<ZonedDateTime>('FREQ=DAILY;BYMONTH=2;BYMONTHDAY=29').getNextDate(seed, seed) ==
                ZonedDateTime.of(2024, 2, 29, 0, 0, 0, 0, zoneId)
    }

    @Timeout(5)
    def 'test DAILY rule with no matching day has no dates'() {
        given: 'a rule for 30 February'
        Recur<LocalDate> recur = ['FREQ=DAILY;BYMONTH=2;BYMONTHDAY=30']
        def seed = LocalDate.of(2026, 1, 1)

        expect: 'the search ends without a date'
        recur.getDates(seed, seed.plusYears(5)) == []
        recur.getNextDate(seed, seed) == null
    }

    def 'test BYDAY with MINUTELY precision'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = new Recur.Builder<LocalDateTime>().frequency(Frequency.DAILY).interval(1)
                .dayList(MO).hourList(16)
                .minuteList(new NumberList('37,38'))
                .until((LocalDateTime) TemporalAdapter.parse('20220519T165900').temporal).build()

        when: 'dates are generated for a period'
        def dates = recur.getDates((LocalDateTime) TemporalAdapter.parse('20220505T143700').temporal,
                (LocalDateTime) TemporalAdapter.parse('20220519T145900').temporal)

        then: 'result matches expected'
        dates == DateList.parse('20220509T163700,20220509T163800,20220516T163700,20220516T163800').dates
    }

    def 'test getdates as stream'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = new Recur.Builder<LocalDateTime>().frequency(Frequency.DAILY).interval(1)
                .dayList(MO).hourList(16)
                .minuteList(new NumberList('37,38'))
                .until((LocalDateTime) TemporalAdapter.parse('20220519T165900').temporal).build()

        when: 'dates are generated for a period'
        def dates = recur.getDatesAsStream((LocalDateTime) TemporalAdapter.parse('20220505T143700').temporal,
                (LocalDateTime) TemporalAdapter.parse('20220505T143700').temporal,
                (LocalDateTime) TemporalAdapter.parse('20220519T145900').temporal, -1).collect(Collectors.toList())

        then: 'result matches expected'
        dates == DateList.parse('20220509T163700,20220509T163800,20220516T163700,20220516T163800').dates
    }

    def 'test unlike temporals'() {
        given: 'a date-time recurrence with date precision in UNTIL field'
        Recur<LocalDateTime> recur = new Recur<>("FREQ=YEARLY;INTERVAL=2;UNTIL=20230101")

        expect: 'dates are returned correctly'
        recur.getDates(LocalDate.of(2020, 1, 1).atStartOfDay(),
                LocalDate.of(2020, 1, 1).atStartOfDay(),
                LocalDate.of(2025, 1, 1).atStartOfDay()) == [
                    LocalDate.of(2020, 1, 1).atStartOfDay(),
                    LocalDate.of(2022, 1, 1).atStartOfDay()]
    }

    def 'test getdates as stream for a large date range'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = new Recur.Builder<LocalDateTime>().frequency(Frequency.DAILY).interval(1)
                .dayList(MO).hourList(16)
                .minuteList(new NumberList('37,38'))
                .until((LocalDateTime) TemporalAdapter.parse('20520519T165900').temporal).build()

        when: 'dates are generated for a period'
        def dates = recur.getDatesAsStream((LocalDateTime) TemporalAdapter.parse('20220505T143700').temporal,
                (LocalDateTime) TemporalAdapter.parse('20220505T143700').temporal,
                (LocalDateTime) TemporalAdapter.parse('20520519T145900').temporal, -1).filter { it.get(ChronoField.YEAR) > 2051 }.collect(Collectors.toList())

        then: 'result matches expected'
        dates == DateList.parse('''20520101T163700, 20520101T163800, 20520108T163700, 20520108T163800,
 20520115T163700, 20520115T163800, 20520122T163700, 20520122T163800, 20520129T163700, 20520129T163800,
 20520205T163700, 20520205T163800, 20520212T163700, 20520212T163800, 20520219T163700, 20520219T163800,
 20520226T163700, 20520226T163800, 20520304T163700, 20520304T163800, 20520311T163700, 20520311T163800,
 20520318T163700, 20520318T163800, 20520325T163700, 20520325T163800, 20520401T163700, 20520401T163800,
 20520408T163700, 20520408T163800, 20520415T163700, 20520415T163800, 20520422T163700, 20520422T163800,
 20520429T163700, 20520429T163800, 20520506T163700, 20520506T163800, 20520513T163700, 20520513T163800''').dates
    }

    @Timeout(5)
    def 'test getdates as string with seed far in the past'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = new Recur.Builder<LocalDateTime>().frequency(Frequency.SECONDLY).interval(1).build()

        when: 'dates are generated for a period'
        def count = recur.getDatesAsStream((LocalDateTime) TemporalAdapter.parse('20200101T000000').temporal,
                (LocalDateTime) TemporalAdapter.parse('20260101T000000').temporal,
                (LocalDateTime) TemporalAdapter.parse('20260131T235959').temporal, -1).count()

        then: 'result matches expected'
        count == 86400 * 31 // number of seconds in January 2026
    }

    def 'test getdates with seed more than Integer.MAX_VALUE increments before the period: #rule'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = new Recur<>(rule)

        when: 'dates are generated for a period'
        // run on a pool thread, as a regression doesn't respond to interrupts and would hang the build
        def count = CompletableFuture.supplyAsync {
            recur.getDatesAsStream((LocalDateTime) TemporalAdapter.parse(seed).temporal,
                    (LocalDateTime) TemporalAdapter.parse('20260101T000000').temporal,
                    (LocalDateTime) TemporalAdapter.parse('20260101T000059').temporal, -1).count()
        }.get(5, TimeUnit.SECONDS)

        then: 'result matches expected'
        count == expectedCount

        where:
        rule                           | seed              | expectedCount
        'FREQ=SECONDLY'                | '19500101T000000' | 60
        'FREQ=SECONDLY;INTERVAL=60'    | '16010101T000000' | 1
    }

    def 'test getnextdate with seed far before the start date: #rule'() {
        given: 'a recurrence rule'
        Recur<LocalDateTime> recur = new Recur<>(rule)

        when: 'the next date is requested decades after the seed'
        // run on a pool thread, as a regression walks every interval from the seed and doesn't respond to interrupts
        def next = CompletableFuture.supplyAsync {
            recur.getNextDate((LocalDateTime) TemporalAdapter.parse(seed).temporal,
                    (LocalDateTime) TemporalAdapter.parse('20260101T000000').temporal)
        }.get(5, TimeUnit.SECONDS)

        then: 'result matches expected'
        next == TemporalAdapter.parse(expected).temporal

        where:
        rule                           | seed              | expected
        'FREQ=SECONDLY'                | '19500101T000000' | '20260101T000001'
        'FREQ=SECONDLY;INTERVAL=60'    | '16010101T000000' | '20260101T000100'
        'FREQ=MINUTELY;BYSECOND=30'    | '19500101T000000' | '20260101T000030'
        'FREQ=SECONDLY'                | '20260101T000000' | '20260101T000001'
    }

    def 'test getdates with a non-positive COUNT skips ahead to the period: #rule'() {
        given: 'a recurrence rule'
        Recur<ZonedDateTime> recur = new Recur<>(rule)

        when: 'dates are generated for a period years after the seed'
        // run on a pool thread, as a regression walks every interval from the seed and doesn't respond to interrupts
        def dates = CompletableFuture.supplyAsync {
            recur.getDates(ZonedDateTime.parse('2016-01-01T00:00Z'),
                    ZonedDateTime.parse('2026-11-22T00:00Z'), ZonedDateTime.parse('2026-11-22T00:00:59Z'))
        }.get(5, TimeUnit.SECONDS)

        then: 'a COUNT of zero or less is treated as no COUNT'
        dates.size() == expectedCount

        where:
        rule                                  | expectedCount
        'FREQ=SECONDLY;COUNT=-1'              | 60
        'FREQ=SECONDLY;COUNT=0'               | 60
        'FREQ=SECONDLY;BYSECOND=8,27;COUNT=-1'| 2
        'FREQ=SECONDLY'                       | 60
    }

    def 'test getdates with a positive COUNT still limits the recurrence set'() {
        given: 'a recurrence rule with a COUNT'
        Recur<ZonedDateTime> recur = new Recur<>('FREQ=DAILY;COUNT=3')

        expect: 'only the counted instances are returned, and none after the COUNT is reached'
        recur.getDates(ZonedDateTime.parse('2026-01-01T00:00Z'),
                ZonedDateTime.parse('2026-01-01T00:00Z'), ZonedDateTime.parse('2026-01-31T00:00Z')).size() == 3
        recur.getDates(ZonedDateTime.parse('2026-01-01T00:00Z'),
                ZonedDateTime.parse('2026-01-10T00:00Z'), ZonedDateTime.parse('2026-01-31T00:00Z')).isEmpty()
    }

    def 'test getnextdate with a non-positive COUNT matches no COUNT: #rule'() {
        given: 'a recurrence rule'
        Recur<ZonedDateTime> recur = new Recur<>(rule)
        def seed = ZonedDateTime.parse('2026-01-01T00:00Z')
        def start = ZonedDateTime.parse('2026-11-22T00:00:30Z')

        expect: 'the next date is the same as for the rule without a COUNT'
        CompletableFuture.supplyAsync { recur.getNextDate(seed, start) }.get(5, TimeUnit.SECONDS) ==
                new Recur<ZonedDateTime>('FREQ=MINUTELY').getNextDate(seed, start)

        where:
        rule << ['FREQ=MINUTELY;COUNT=-1', 'FREQ=MINUTELY;COUNT=0']
    }

    @Timeout(5)
    def 'test secondly with multiple filtering rules'() {
        given: 'a recurrence rule'
        System.setProperty("net.fortuna.ical4j.recur.maxincrementcount", String.valueOf(50_000_000))
        Recur<LocalDateTime> recur = new Recur("FREQ=SECONDLY;INTERVAL=1;BYMONTH=1;BYMONTHDAY=31;BYHOUR=23;BYMINUTE=59;BYSECOND=0")

        when: 'dates are generated for a period'
        def count = recur.getDatesAsStream((LocalDateTime) TemporalAdapter.parse('20200101T000000').temporal,
                (LocalDateTime) TemporalAdapter.parse('20260101T000000').temporal,
                (LocalDateTime) TemporalAdapter.parse('20260131T235959').temporal, -1).count()

        then: 'result matches expected'
        count == 1

        cleanup:
        System.clearProperty("net.fortuna.ical4j.recur.maxincrementcount")
    }

    def 'test getdates across a DST-change'() {
        given: 'a recurrence rule'
        ZoneId zoneId = ZoneId.of("America/Los_Angeles")
        Recur<ZonedDateTime> rrule = new Recur<>("FREQ=WEEKLY;INTERVAL=1;BYDAY=FR,SA,SU,MO")

        and: 'a period that crosses a tz change boundary (DST -> STD)'
        ZonedDateTime seed = ZonedDateTime.of(2000, 2, 1, 0, 59, 0, 0, zoneId)
        Period <ZonedDateTime> period = new Period<>(
                Instant.parse("2019-10-20T20:00:00Z").atZone(zoneId),
                Instant.parse("2019-11-10T00:00:00Z").atZone(zoneId)
        )

        when: 'dates are calculated for the period'
        List<ZonedDateTime> list = rrule.getDates(seed, period)

        then: 'result matched expected'
        ZonedDateTime.of(2019, 11, 3, 0, 59, 0, 0, zoneId).equals(list.get(7))
    }

    def 'test getdates across a DST-change both ways'() {
        given: 'a recurrence rule'
        ZoneId zoneId = ZoneId.of("America/Los_Angeles")
        Recur<ZonedDateTime> rrule = new Recur<>("FREQ=DAILY;COUNT=10;INTERVAL=1")

        and: 'a period that crosses a tz change boundary (DST -> STD)'
        ZonedDateTime seed = ZonedDateTime.of(2025, 3, 5, hour, 0, 0, 0, zoneId)
        Period <ZonedDateTime> period = new Period<>(
                LocalDateTime.parse(pStart).atZone(zoneId),
                LocalDateTime.parse(pEnd).atZone(zoneId)
        )

        when: 'dates are calculated for the period'
        List<ZonedDateTime> list = rrule.getDates(seed, period)

        then: 'result matched expected'
        list as String == expectedList

        where:
        hour    | pStart                  | pEnd                  | expectedList
        5       | "2025-03-05T05:00:00"   | "2025-03-14T05:00:00" | '[2025-03-05T05:00-08:00[America/Los_Angeles], 2025-03-06T05:00-08:00[America/Los_Angeles], 2025-03-07T05:00-08:00[America/Los_Angeles], 2025-03-08T05:00-08:00[America/Los_Angeles], 2025-03-09T05:00-07:00[America/Los_Angeles], 2025-03-10T05:00-07:00[America/Los_Angeles], 2025-03-11T05:00-07:00[America/Los_Angeles], 2025-03-12T05:00-07:00[America/Los_Angeles], 2025-03-13T05:00-07:00[America/Los_Angeles], 2025-03-14T05:00-07:00[America/Los_Angeles]]'
        2       | "2025-03-05T02:00:00"   | "2025-03-14T02:00:00" | '[2025-03-05T02:00-08:00[America/Los_Angeles], 2025-03-06T02:00-08:00[America/Los_Angeles], 2025-03-07T02:00-08:00[America/Los_Angeles], 2025-03-08T02:00-08:00[America/Los_Angeles], 2025-03-09T03:00-07:00[America/Los_Angeles], 2025-03-10T02:00-07:00[America/Los_Angeles], 2025-03-11T02:00-07:00[America/Los_Angeles], 2025-03-12T02:00-07:00[America/Los_Angeles], 2025-03-13T02:00-07:00[America/Los_Angeles], 2025-03-14T02:00-07:00[America/Los_Angeles]]'
    }

    @Timeout(5)
    def 'test conflicting rule execution times, also with high maxincrementcount'() {
        given: 'a recurrence rule with conflicting rule execution'
        System.setProperty("net.fortuna.ical4j.recur.maxincrementcount", String.valueOf(50_000_000))
        Recur<LocalDateTime> recur = new Recur<>("FREQ=MONTHLY;BYMONTHDAY=1;BYDAY=2SU")

        and: 'a period that would cause a lot of iterations if not handled correctly'
        LocalDateTime seed = LocalDateTime.of(2022, 1, 1, 0, 0)
        LocalDateTime start = LocalDateTime.of(2022, 1, 1, 0, 0)
        LocalDateTime end = LocalDateTime.of(2024, 1, 1, 0, 0)

        when: 'dates are generated for a period'
        List<LocalDateTime> dates = recur.getDates(seed, start, end)

        then: 'result matches expected'
        dates == []

        cleanup:
        System.clearProperty("net.fortuna.ical4j.recur.maxincrementcount")
    }

    @Unroll
    def "test invalid rule: #rruleString"() {
        when: "creating a new Recur with #rruleString"
        new Recur(rruleString)

        then: "an IllegalArgumentException is thrown with message: #expectedMessage"
        def e = thrown(IllegalArgumentException)
        e.message == expectedMessage

        where:
        rruleString                       | expectedMessage
        'FREQ=9'                          | 'Invalid value 9 for FREQ'
        'FREQ=WEEKLY;INTERVAL=1;BYDAY=CO' | 'Invalid value CO for BYDAY'
    }

    def 'assert parsing recurrence rules'() {
        when: 'a Recur is created from the string'
        Recur recur = [ruleString]

        then: 'the Recur value matches the original string'
        recur.toString().equalsIgnoreCase(ruleString)

        where:
        ruleString << [
                "FREQ=MONTHLY;BYMONTHDAY=1,15;BYDAY=MO,TU,WE,TH,FR;BYHOUR=9;BYMINUTE=0;BYSECOND=0",
                "FREQ=WEEKLY;WKST=su;INTERVAL=2;BYDAY=Su",
                "FREQ=WEEKLY;wkst=MO;Interval=2;ByDay=SU,MO",
                "FREQ=weekly;WKST=SU;INTERVAL=2;BYDAY=SU,MO",
                "FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR,SA,SU;BYHOUR=0;BYMINUTE=5",
                "freq=YEARLY;BYWEEKNO=20;BYDAY=MO"
        ]
    }

    def 'verify equality with an equal WKST that is another instance'() {
        given: 'a recurrence rule parsed from a string'
        def recur = new Recur<LocalDate>('FREQ=WEEKLY;WKST=MO;BYDAY=TU')

        and: 'a copy with an equal week start day that is not the same instance'
        def copy = new Recur.Builder<LocalDate>(recur).weekStartDay(new WeekDay('MO')).build()

        and: 'a copy made by serialization'
        def bytes = new ByteArrayOutputStream()
        new ObjectOutputStream(bytes).withCloseable { it.writeObject(recur) }
        def restored = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray())).withCloseable { it.readObject() }

        expect:
        recur.equals(copy)
        recur.equals(restored)
        recur.hashCode() == copy.hashCode()

        and: 'another week start day still makes a difference'
        !recur.equals(new Recur.Builder<LocalDate>(recur).weekStartDay(new WeekDay('SU')).build())
    }

    @Unroll
    def 'verify yearly recurrence with UTC start date in system timezone: #systemTimezone'() {
        setup: 'override platform default timezone'
        def originalTimezone = java.util.TimeZone.getDefault()
        java.util.TimeZone.setDefault(TimeZone.getTimeZone(systemTimezone))

        and: 'parse recurrence rule and UTC start date'
        def recur = new Recur("FREQ=YEARLY;INTERVAL=1")
        def startDate = TemporalAdapter.parse("20250302T000000Z").temporal
        def rangeStart = TemporalAdapter.parse("20250101T000000Z").temporal
        def rangeEnd = TemporalAdapter.parse("20251231T000000Z").temporal

        expect:
        def dates = recur.getDates(startDate, rangeStart, rangeEnd)
        dates.size() == 1
        dates[0] == startDate

        cleanup:
        java.util.TimeZone.setDefault(originalTimezone)

        where:
        systemTimezone << ['UTC', 'America/New_York', 'America/Los_Angeles', 'Asia/Kolkata']
    }
}
