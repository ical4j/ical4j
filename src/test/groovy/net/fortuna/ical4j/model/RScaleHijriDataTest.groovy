/*
 *  Copyright (c) 2026, Ben Fortuna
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

package net.fortuna.ical4j.model

import spock.lang.Specification

import java.nio.file.FileSystems
import java.nio.file.Files
import java.nio.file.Path

/**
 * java.time reads the Umm al-Qura calendar from a resource of the JDK, which a GraalVM native image only has if it is
 * asked for. Rules in other calendars must work without it.
 */
class RScaleHijriDataTest extends Specification {

    /** The resources of the JDK with the data of the Hijri calendar, as paths in the java.base module. */
    static List<String> hijriData() {
        def module = FileSystems.getFileSystem(URI.create('jrt:/')).getPath('modules', 'java.base')
        Files.list(module.resolve('java/time/chrono')).withCloseable { files ->
            files.map { module.relativize(it).toString() }.filter { it.endsWith('.properties') }.collect()
        }
    }

    def 'rules in other calendars do not read the data of the Umm al-Qura calendar'() {
        given: 'a JVM where the data is replaced by empty files'
        def patch = Files.createTempDirectory('hijri-data')
        hijriData().each {
            Path file = patch.resolve(it)
            Files.createDirectories(file.parent)
            Files.createFile(file)
        }

        and: 'rules with their dates, of which the last one shows that the data is missing'
        def expected = [
                'FREQ=DAILY;COUNT=2'                                                    : '[2025-01-01, 2025-01-02]',
                'RSCALE=GREGORIAN;FREQ=YEARLY;BYMONTH=2;BYMONTHDAY=1;COUNT=2'           : '[2025-02-01, 2026-02-01]',
                'RSCALE=COPTIC;FREQ=YEARLY;BYMONTH=1;BYMONTHDAY=1;COUNT=2'              : '[2025-09-11, 2026-09-11]',
                'RSCALE=ISLAMIC-CIVIL;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1;COUNT=2'       : '[2025-03-01, 2026-02-18]',
                'RSCALE=ISLAMIC-TBLA;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1;COUNT=2'        : '[2025-02-28, 2026-02-17]',
                'BYYEARDAY=1;BYSETPOS=1;RSCALE=ISLAMICC;FREQ=YEARLY;COUNT=1'            : '[2025-06-27]',
                'RSCALE=ISLAMIC;FREQ=YEARLY;BYMONTH=9;BYMONTHDAY=1;COUNT=2'             : 'failed'
        ]

        when:
        def (exitCode, output) = GlobalZoneResolutionTest.fork(['--patch-module', "java.base=$patch".toString(),
                                                                RScaleHijriDataProbe.name] + expected.keySet())

        then:
        exitCode == 0
        output.readLines().findAll { it.contains(' -> ') } == expected.collect { "$it.key -> $it.value".toString() }

        cleanup:
        patch.toFile().deleteDir()
    }

    def 'the native image configuration includes the data of the Umm al-Qura calendar'() {
        given:
        def config = getClass().getResource('/META-INF/native-image/com.fortuna.ical4j/resource-config.json').text
        def patterns = (config =~ /"pattern"\s*:\s*"([^"]+)"/).collect { it[1].replace('\\\\', '\\') }

        expect:
        !hijriData().isEmpty()
        hijriData().every { resource -> patterns.any { resource ==~ it } }
    }
}
