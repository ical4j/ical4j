## 1. Tests first (red)

- [x] 1.1 Add `CalendarOutputterValidationSpec`: a validating outputter throws for an event without `UID`, an alarm without `ACTION`, and both (#668), and writes nothing; a valid calendar is written; a non-validating outputter writes an invalid calendar; relaxed validation writes an event without `UID` but still rejects an alarm without `ACTION`.

## 2. Throw on validation errors

- [x] 2.1 In `CalendarOutputter.output(Calendar, Writer)`, throw `ValidationException` listing the ERROR entries when validating and `hasErrors()` (D1, D2).
- [x] 2.2 Update the class, constructor and `output` Javadoc.

## 3. Verify

- [x] 3.1 `CalendarOutputterValidationSpec` passes.
- [x] 3.2 `./gradlew check` passes.
- [x] 3.3 `openspec validate outputter-throws-on-validation-errors --strict`.

## 4. Land

- [x] 4.1 PR against `develop` referencing #668, with a release note for 4.6. **PR #1046.**
