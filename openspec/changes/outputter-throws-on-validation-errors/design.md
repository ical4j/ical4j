## Context

`CalendarOutputter.output(Calendar, Writer)` calls `calendar.validate()` when validating. Up to 3.2.12 that call threw on failure. In 4.x it returns a `ValidationResult`, and since 667ab945e the outputter logs `result` at WARN when `hasErrors()` and writes regardless.

## Goals / Non-Goals

**Goals:**
- A validating outputter rejects a calendar with validation errors, as its Javadoc says.
- Relaxed validation keeps working as the way to accept the relaxable errors.

**Non-Goals:**
- Changing which rules report errors, or which support relaxed mode.
- Changing the default of the no-argument constructor.

## Decisions

### D1. Throw on ERROR entries only, before writing

Validate before opening the `FoldingWriter`, so a rejected calendar writes nothing rather than a partial stream. WARNING entries, including relaxed-mode ones, don't stop output.

### D2. A message, not a result, on the exception

`ValidationException` gets a message listing the ERROR entries as `<context>: <message>`, sorted so the message is stable. No new constructor or field is added: a caller that needs the entries can call `calendar.validate()` itself, and the exception stays serialisable without making `ValidationResult` serialisable.

### D3. Keep the no-argument constructor validating

It has always validated, and its Javadoc has always described it as validating. Making it non-validating would hide the errors the change is meant to surface. The release note points to `CalendarOutputter(false)` and the relaxed hint for code that relied on the warning.
