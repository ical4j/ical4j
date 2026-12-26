## ADDED Requirements

### Requirement: A validating CalendarOutputter SHALL reject a calendar with validation errors

When a `CalendarOutputter` is validating (the default, or constructed with `validating` set to `true`), `output` SHALL validate the calendar before writing anything. If the `ValidationResult` contains any entry of severity `ERROR`, `output` SHALL throw a `ValidationException` whose message names the context and message of each such entry, and SHALL write nothing. Entries of severity `WARNING` SHALL NOT prevent output. A non-validating `CalendarOutputter` SHALL write the calendar without validating it.

#### Scenario: Event without UID and alarm without ACTION (#668)

- **WHEN** a calendar with PRODID and VERSION holds a `VEVENT` with no `UID` that contains a `VALARM` with a `TRIGGER` and no `ACTION`
- **AND** it is written with `new CalendarOutputter(true)`
- **THEN** a `ValidationException` is thrown whose message mentions `VEVENT`, `UID`, `VALARM` and `ACTION`
- **AND** nothing is written to the writer

#### Scenario: Valid calendar

- **WHEN** a calendar with PRODID and VERSION holds a `VEVENT` with `UID`, `DTSTAMP`, `DTSTART`, `DURATION` and `SUMMARY`
- **AND** it is written with `new CalendarOutputter()`
- **THEN** the calendar is written and no exception is thrown

#### Scenario: Non-validating outputter

- **WHEN** the calendar from the #668 scenario is written with `new CalendarOutputter(false)`
- **THEN** the calendar is written, including the `VALARM`

#### Scenario: Relaxed validation downgrades a relaxable error

- **WHEN** the `ical4j.validation.relaxed` hint is enabled
- **AND** a calendar holding a `VEVENT` with no `UID` is written with `new CalendarOutputter()`
- **THEN** the calendar is written, because the missing `UID` is reported as a `WARNING`

#### Scenario: Relaxed validation keeps errors that don't support relaxed mode

- **WHEN** the `ical4j.validation.relaxed` hint is enabled
- **AND** a calendar holding a `VEVENT` with a `UID` and a `VALARM` with no `ACTION` is written with `new CalendarOutputter()`
- **THEN** a `ValidationException` is thrown whose message mentions `ACTION`
