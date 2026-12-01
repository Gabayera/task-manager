# Changelog

All notable changes to this project are recorded in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Assignment 6] — Implementing and Unit Testing a Feature — 2026-11-25

**Feature:** due-date reminders (FR-14, UC-06, `docs/features /reminders.feature`).

### Added
- `ReminderService` (service layer). `getReminders(userId)` returns the tasks that are overdue or due within the next 24 hours and are not `DONE`/`CANCELLED`, sorted by due date. `isOverdue(task)` identifies the entries the UI marks with `!`. Uses an injectable `java.time.Clock`, as required by `docs/architecture.md` §4.2.
- `ReminderServiceTest`: 6 unit tests, 4 for valid behaviour and 2 for error conditions (blank/`null` user id → `ValidationException`; `null` repository → `NullPointerException`). They use a fixed clock and an in-memory repository.
- `ReminderDemo` and `run-reminders.sh` / `run-reminders.bat`: a stand-alone demo of the feature, until the full `ConsoleUI` exists.
- `CHANGELOG.md` (this file).

### Changed
- `README.md`: replaced the outdated compile/run instructions with the real build/test scripts. Added a section on running the reminder feature and its unit tests.
- `AllTests`: registered `ReminderServiceTest` and removed the duplicate `CategoryServiceTest` entry (it was being run twice).

### Fixed
- `TaskServiceTest.testCreateAndGetTask` used the fixed due date 2025-02-01. That date is now in the past, so `Task` rejected it ("dueDate cannot be before the creation date") and the test failed. It now uses a date 30 days in the future.

### Test result
`./test.sh` → `70 passed, 0 failed, 70 total`

### Contributors
<!-- Fill in who did what before submitting, e.g.: -->
- Matin Habibi — …
- Amir Hossein Yazdanparast — …
- Pedram Merrikh — …
