# iCal4j - iCalendar parser and object model

[RFC2445]: https://tools.ietf.org/html/rfc2445
[RFC2446]: https://tools.ietf.org/html/rfc2446
[RFC2447]: https://tools.ietf.org/html/rfc2447

[RFC5545]: https://tools.ietf.org/html/rfc5545
[RFC5546]: https://tools.ietf.org/html/rfc5546
[RFC6047]: https://datatracker.ietf.org/doc/html/rfc6047
[RFC6868]: https://datatracker.ietf.org/doc/html/rfc6868
[RFC7808]: https://datatracker.ietf.org/doc/html/rfc7808
[RFC7953]: https://datatracker.ietf.org/doc/html/rfc7953
[RFC7986]: https://datatracker.ietf.org/doc/html/rfc7986
[RFC7529]: https://datatracker.ietf.org/doc/html/rfc7529
[RFC9073]: https://datatracker.ietf.org/doc/html/rfc9073
[RFC9074]: https://datatracker.ietf.org/doc/html/rfc9074
[RFC9253]: https://www.rfc-editor.org/rfc/rfc9253.html

[Maven Central]: https://central.sonatype.com/artifact/org.mnode.ical4j/ical4j

[Java Legacy Date-Time Code]: https://docs.oracle.com/javase/tutorial/datetime/iso/legacy.html

[Introduction]: #introduction

[Setup]: #setup
[System requirements]: #system-requirements
[Release downloads]: #release-downloads
[Install with Maven]: #install-with-maven
[Install with Gradle]: #install-with-gradle

[Usage]: #usage

[Examples]: #examples

[References]: #references
[Specifications]: #specifications

[Configuration]: #configuration
[Compatibility Hints]: #compatibility-hints

[Limitations]: #limitations

[Development]: #development
[Building with Gradle]: #building-with-gradle
[Redistribution]: #redistribution
[Contributing]: #contributing

#### Table of Contents

1. [Introduction - What is iCal4j?][Introduction]
2. [Setup - Download and installation of iCal4j][Setup]
    - [System requirements - What is required to use iCal4j][System requirements]
    - [Release downloads - Where to get iCal4j][Release downloads]
    - [Install with Maven]
    - [Install with Gradle]
3. [Usage - The iCal4j object model and how to use it][Usage]
    - [Examples - common usage scenarios][Examples]
4. [References][References]
5. [Configuration options][Configuration]
    - [Compatibility Hints]
7. [Development - Guide for contributing to the iCal4j project][Development]
    - [Building with Gradle]
    - [Redistribution]
    - [Contributing to iCal4j][Contributing]

## Introduction

iCal4j is a Java library used to read and write iCalendar data streams as defined in [RFC2445]. The iCalendar standard
provides a common data format used to store information about calendar-specific data such as events, appointments, to-do
lists, etc. All of the popular calendaring tools, such as Lotus Notes, Outlook and Apple's iCal also support the iCalendar
standard.

 - For a concise description of the goals and directions of iCal4j please
 take a look at the [open issues](https://github.com/ical4j/ical4j/issues).

 - You will find examples of how to use iCal4j in [the official website](https://www.ical4j.org/examples/)
 and throughout the [API documentation](https://ical4j.github.io/docs/ical4j/api).

 - Detailed descriptions of changes included in each release may be found
 in the [CHANGELOG](https://ical4j.github.io/docs/ical4j/release-notes).
 
 - iCal4j was created with the help of [Open Source](http://opensource.org) software.


## Setup

### System requirements

 - Version 4.x - Java 11 or later
 - Version 3.x - Java 8 or later
 - Version 2.x - Java 7 or later

See the [security policy](SECURITY.md#supported-versions) for the release line that receives security fixes.

### Dependencies

For iCal4j 4.5.x, Maven and Gradle automatically include `slf4j-api`, `commons-codec`, `commons-lang3`
and `threeten-extra`. The table lists the optional features and any additional dependencies they need.

| Optional feature | Maven dependency | Gradle capability |
|---|---|---|
| Caffeine timezone cache | `com.github.ben-manes.caffeine:caffeine` | `org.mnode.ical4j:ical4j-caffeine-timezone-cache` |
| Filter expressions | `org.jparsec:jparsec` | `org.mnode.ical4j:ical4j-filter-expressions` |
| Schema validation | No additional dependency | `org.mnode.ical4j:ical4j-schema-validation` |

From 4.6.0 the Groovy DSL (`ContentBuilder`), the Groovy extension methods and the list metaclasses are a separate
artifact, `org.mnode.ical4j:ical4j-groovy`, which brings in iCal4j and Groovy. The builder classes are in the
`net.fortuna.ical4j.groovy.builder` package. In 4.5.x they are part of the core jar, enabled with the
`org.mnode.ical4j:ical4j-groovy-dsl` capability.

### Release Downloads

Replace `ICAL4J_VERSION` in the examples below with the version you choose from [Maven Central].

### Install with Maven

```xml
<dependency>
    <groupId>org.mnode.ical4j</groupId>
    <artifactId>ical4j</artifactId>
    <version>ICAL4J_VERSION</version>
</dependency>
```

### Install with Gradle

```groovy
dependencies {
    implementation("org.mnode.ical4j:ical4j:ICAL4J_VERSION")
}
```

To enable an optional feature, add a second dependency alongside the base module.
This example enables filter expressions.

```groovy
dependencies {
    implementation("org.mnode.ical4j:ical4j:ICAL4J_VERSION")
    implementation("org.mnode.ical4j:ical4j:ICAL4J_VERSION") {
        capabilities { requireCapability("org.mnode.ical4j:ical4j-filter-expressions") }
    }
}
```

To use the Groovy DSL, add the `ical4j-groovy` artifact instead:

```groovy
dependencies {
    implementation("org.mnode.ical4j:ical4j-groovy:ICAL4J_VERSION")
}
```


## Usage

### iCal4j 4.x (new Java Date/Time API)

The following table provides a comparison between the old and
the new date/time API for creating dates and date-based properties:

| Description | New API | Old API |
|-------------|---------|---------|
| DTSTART with date value | `new DtStart<>(LocalDate.now())` | `new DtStart(new org.mnode.ical4j.model.Date())` |
| DTSTART with date-time value | `new DtStart<>(ZoneDateTime.now())` | `new DtStart(new org.mnode.ical4j.model.DateTime())` |
| DTSTART with specific timezone | `new DtStart<>(ZonedDateTime.now(tzReg.getTimeZone("Australia/Melbourne").toZoneId()));` | `dtStart = new DtStart(new org.mnode.ical4j.model.DateTime()); dtStart.setTimeZone(tzReg.getTimeZone("Australia/Melbourne"));` |
| Parse a DATE-TIME string | `TemporalAdapter.parse("20130101T120000Z")` | `new org.mnode.ical4j.model.DateTime("20130101T120000Z")` |
| Parse a DATE string | `TemporalAdapter.parse("20200229")` | `new org.mnode.ical4j.model.Date("20200229")` |

You may also find the [Java Legacy Date-Time Code] web page useful.
 
### iCal4j 3.x (old Java Date API)

### Examples


## References

* [RFC5545] - Internet Calendaring and Scheduling Core Object Specification (iCalendar)
* [RFC5546] - iCalendar Transport-Independent Interoperability Protocol (iTIP)
* [RFC6047] - iCalendar Message-Based Interoperability Protocol (iMIP)
* [RFC6868] - Parameter Value Encoding in iCalendar and vCard
* [RFC7953] - Calendar Availability
* [RFC7808] - Time Zone Data Distribution Service
* [RFC7986] - New Properties for iCalendar
* [RFC7529] - Non-Gregorian Recurrence Rules in iCalendar
* [RFC9073] - Event Publishing Extensions to iCalendar
* [RFC9074] - "VALARM" Extensions for iCalendar
* [RFC9253] - Support for iCalendar Relationships


## Configuration

    net.fortuna.ical4j.parser=net.fortuna.ical4j.data.HCalendarParserFactory

    net.fortuna.ical4j.timezone.registry=net.fortuna.ical4j.model.DefaultTimeZoneRegistryFactory

    # Disabled by default. Set to true to fetch updated definitions from each timezone's TZURL.
    net.fortuna.ical4j.timezone.update.enabled={true|false}

    net.fortuna.ical4j.factory.decoder=net.fortuna.ical4j.util.DefaultDecoderFactory

    net.fortuna.ical4j.factory.encoder=net.fortuna.ical4j.util.DefaultEncoderFactory

    net.fortuna.ical4j.recur.maxincrementcount=1000

    # Most candidates the BY* parts of a recurrence rule may expand one recurrence period to; a rule that would
    # exceed it throws IllegalArgumentException. A value less than 1 removes the limit.
    net.fortuna.ical4j.recur.maxcandidates=100000

    # Most occurrences getOccurrences() returns, each a full copy of the component; more throws
    # IllegalArgumentException. A value less than 1 removes the limit.
    net.fortuna.ical4j.recur.maxoccurrences=10000

    # Most dates calculateRecurrenceSet() generates from the recurrence rules (and, separately, the exception rules) of
    # one component; more throws IllegalArgumentException. A value less than 1 removes the limit.
    net.fortuna.ical4j.recur.maxperiods=100000

    # Size in bytes from which decoded inline ATTACH data is held in a memory-mapped temporary file (deleted once
    # mapped) instead of on the heap. A negative value keeps all inline data on the heap.
    net.fortuna.ical4j.attach.mapped.threshold=1048576
    
    net.fortuna.ical4j.timezone.cache.impl=net.fortuna.ical4j.util.MapTimeZoneCache


### Compatibility Hints
 
#### Explicit non-TEXT property values

Properties that support TEXT escaping preserve literal backslashes when they declare an
explicit non-TEXT `VALUE` type. For example, `\,` is read as a backslash and comma rather
than just a comma. Relaxed parsing and the compatibility hints do not restore the previous
unescaping behavior. Filter operands with an explicit non-TEXT `VALUE` also compare those
characters literally.

When writing these properties, raw CR, LF, and CRLF are emitted as `\n` to keep them on
one content line. Reading the result yields a literal backslash followed by `n`. An
original line break and an original literal `\n` therefore have the same serialized form.

#### Relaxed Parsing
    
    ical4j.parsing.relaxed={true|false}

 iCal4j now has the capability to "relax" its parsing rules to enable parsing of
 *.ics files that don't properly conform to the iCalendar specification (RFC2445)
 
 This property is intended as a general relaxation of parsing rules to allow for parsing
 otherwise invalid calendar files. Initially enabling this property will allow for the
 creation of properties and components with illegal names (e.g. Mozilla Calendar's "X"
 property). Note that although this will allow for parsing calendars with illegal names,
 validation will still identify such names as an error in the calendar model.
 
 - You can relax iCal4j's unfolding rules by specifying the following system property:
    
        ical4j.unfolding.relaxed={true|false}
 
 Note that I believe this problem is not restricted to Mozilla calendaring
 products, but rather may be caused by UNIX/Linux-based applications relying on the
 default newline character (LF) to fold long lines (KOrganizer also seems to have this
 problem). This is, however, still incorrect as by definition long lines are folded
 using a (CRLF) combination.
 
 I've obtained a couple of samples of non-standard iCalendar files that I've included
 in the latest release (0.9.11). There is a Sunbird, phpicalendar, and a KOrganizer
 sample there (open them in Notepad on Windows to see what I mean).

 It seems that phpicalendar and KOrganizer always use LF instead of CRLF, and in
 addition KOrganizer seems to fold all property parameters and values (similar to
 Mozilla Calendar/Sunbird).

 Mozilla Calendar/Sunbird uses CRLF to fold all property parameter/values, however it
 uses just LF to fold long lines (i.e. longer than 75 characters).

 The latest release of iCal4j includes changes to UnfoldingReader that should work
 correctly with Mozilla Calendar/Sunbird, as long as the ical4j.unfolding.relaxed
 system property is set to true.

 KOrganizer/phpicalendar files should also work with the relaxed property, although
 because ALL lines are separated with just LF it also relies on the StreamTokenizer to
 correctly identify LF as a newline on Windows, and CRLF as a newline on UNIX/Linux. The
 API documentation for Java 1.5 says that it does do this, so if you still see problems
 with parsing it could be a bug in the Java implementation.

 
 The full set of system properties may be found in
 net.fortuna.ical4j.util.CompatibilityHints.


#### iCal4j and Timezones

##### iCal4j 4.x

iCal4j 4.x introduces support for the new Java Date/Time API. This is a major change to how
dates are represented in iCal4j, as the following table outlines:

| Description | iCal4j 4.x | iCal4j 3.x |
|-------------|---------|---------|
| 3.3.4.  Date | `TemporalAdapter<LocalDate>` | `org.mnode.ical4j.model.Date` |
| **3.3.5.  Date-Time** |  | |
| *FORM #1: DATE WITH LOCAL TIME* | `TemporalAdapter<LocalDateTime>` | `org.mnode.ical4j.model.DateTime` |
| *FORM #2: DATE WITH UTC TIME* | `TemporalAdapter<Instant>` | `org.mnode.ical4j.model.DateTime` |
| *FORM #3: DATE WITH LOCAL TIME AND TIME ZONE REFERENCE* | `TemporalAdapter<ZonedDateTime>` | `org.mnode.ical4j.model.DateTime` |
| 3.3.6.  Duration | `TemporalAmountAdapter` | `org.mnode.ical4j.model.Dur` |
| 3.3.9.  Period of Time | `Period<T extends Temporal>` | `org.mnode.ical4j.model.Period` |
| **3.3.12.  Time** | | | 
| *FORM #1 LOCAL TIME* | `TemporalAdapter<LocalTime>` | `org.mnode.ical4j.model.Time` | 
| *FORM #2: UTC TIME* | `TemporalAdapter<Instant>` | `org.mnode.ical4j.model.Time` | 
| *FORM #3: LOCAL TIME AND TIME ZONE REFERENCE* | `TemporalAdapter<OffsetTime>` | `org.mnode.ical4j.model.Time` | 

##### iCal4j 3.x

    net.fortuna.ical4j.timezone.date.floating={true|false}

 Supporting timezones in an iCalendar implementation can be a complicated process,
 mostly due to the fact that there is not a definitive list of timezone definitions
 used by all iCalendar implementations. This means that an iCalendar file may be
 produced by one implementation and, if the file does not include all definitions
 for timezones relevant to the calendar properties, an alternate implementation
 may not know how to interpret the timezone identified in the calendar (or worse,
 it may interpret the timezone differently to the original implementation). All
 of these possibilities mean unpredictable behaviour which, to put it nicely, is
 not desireable.
 
 iCal4j approaches the problem of timezones in two ways: The first and by far the
 preferred approach is for iCalendar files to include definitions for all timezones
 referenced in the calendar object. To support this, when an existing calendar is
 parsed a list of VTimeZone definitions contained in the calendar is constructed.
 This list may then be queried whenever a VTimeZone definition is required.
 
 The second approach is to rely on a registry of VTimeZone definitions. iCal4j
 includes a default registry of timezone definitions (derived from the Olson timezone
 database - a defacto standard for timezone definitions), or you may also provide your
 own registry implementation from which to retreieve timezones. This approach is
 required when constructing new iCalendar files.
 
 Note that the intention of the iCal4j model is not to provide continuous validation
 feedback for every change in the model. For this reason you are free to change
 timezones on Time objects, remove or add TzId parameters, remove or add VTimeZone
 definitions, etc. without restriction. However when validation is run (automatically
 on output of the calendar) you will be notified if the changes are invalid.

#### Validation
    
    ical4j.validation.relaxed={true|false}


#### Micosoft Outlook compatibility
    
    ical4j.compatibility.outlook={true|false}

Behaviour:

* Enforces a folding length of 75 characters (by default ical4j will fold at 73 characters)
* Allows for spaces when parsing a WEEKDAY list

Microsoft Outlook also appears to provide quoted TZID parameter values, as follows:
 
    DTSTART;TZID="Pacific Time (US & Canada),Tijuana":20041011T223000

#### Lotus Notes compatibility

    ical4j.compatibility.notes={true|false}

## Development

### Building with Gradle

iCal4j includes the Gradle wrapper for a simpler and more consistent build. Building requires **Java 17 or newer**;
the published library targets Java 11.

**Run the tests and all checks** (the same checks CI runs on pull requests)

    ./gradlew check

**Install a snapshot into your local Maven repository**

    ./gradlew publishToMavenLocal

The `Makefile` wraps these and the maintainer release tasks, for example `make check`, `make install` and
`make release`. See [CONTRIBUTING.md](CONTRIBUTING.md) for the full development setup.

### Redistribution

If you intend to use and distribute iCal4j in your own project please
follow these very simple guidelines:
 
 - Make a copy of LICENSE.txt, rename it to LICENSE.ical4j, and save
 it to the directory where you are re-distributing the iCal4j JAR.
 
 - I don't recommend extracting the iCal4j classes from its JAR and package
 in another JAR along with other classes. It may lead to version incompatibilites
 in the future. Rather I would suggest to include the ical4j.jar in your classpath
 as required.

### Contributing

Open source software is made stronger by the community that supports it. Through participation you not only contribute to the quality of the software, but also gain a deeper insight into the inner workings.

Contributions may be in the form of feature enhancements, bug fixes, test cases, documentation and forum participation. If you have a question, just ask in [Discussions](https://github.com/orgs/ical4j/discussions). If you have an answer, write it down.

See [CONTRIBUTING.md](CONTRIBUTING.md) for how to set up a development build and get a pull request merged, and
[SECURITY.md](SECURITY.md) for reporting vulnerabilities privately.

And if you are somehow constrained from participation, through corporate policy or otherwise, consider financial support. After all, if you are profiting from open source it's only fair to give something back to the community that make it all possible.
