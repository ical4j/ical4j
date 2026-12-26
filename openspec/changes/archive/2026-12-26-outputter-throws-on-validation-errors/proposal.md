## Why

`CalendarOutputter` is validating by default, and its Javadoc says `output` throws `ValidationException` "where calendar validation fails". Since 667ab945e (2023, released in 3.2.13 and 4.0.0), when `Calendar.validate()` changed to return a `ValidationResult` instead of throwing, the outputter only logs a warning and writes the calendar anyway (issue #668).

So a validating outputter no longer catches anything. The reporter in #668 wrote an event with no `UID` and an alarm with no `ACTION` through `new CalendarOutputter(true)`. ical4j logged both errors and wrote the file, and Nextcloud then rejected it on import. The constructor argument and the Javadoc both promise the check that ical4j made up to 3.2.12.

## What Changes

- A validating `CalendarOutputter` throws `ValidationException` when `Calendar.validate()` reports any entry of severity `ERROR`, and writes nothing. The message lists each error as `<context>: <message>`.
- WARNING entries don't stop output. With the `ical4j.validation.relaxed` hint enabled, rules that support relaxed validation (such as a missing `UID` or `DTSTAMP`) report warnings, so relaxed mode remains a way to write such calendars.
- `new CalendarOutputter(false)` writes without validating, as before.
- The class and method Javadoc describes this.

## Capabilities

### New Capabilities
<!-- None. -->

### Modified Capabilities
- `calendar-validation`: adds a requirement for how a validating `CalendarOutputter` handles validation errors.

## Impact

- **Code:** `net.fortuna.ical4j.data.CalendarOutputter`.
- **Behaviour change:** code that writes invalid calendars with `new CalendarOutputter()` or `new CalendarOutputter(true)` now gets a `ValidationException` (unchecked) instead of a log warning. Such code can fix the calendar, enable relaxed validation, or use `new CalendarOutputter(false)`. This belongs in a minor release (4.6), with a release note.
- **APIs and dependencies:** no signature changes. `output` already declares `ValidationException`.
- **Tests:** `CalendarOutputterValidationSpec`.
