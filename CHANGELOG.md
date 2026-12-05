# Changelog

All notable changes to this project are recorded in this file.
The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Assignment 7] — Executable Implementation and Data Persistence — 2026-12-05

**Feature:** persistent, never-reused ids (data-model.md §4–5, Rule 6.3.4), plus an executable app, a tool to view the stored data, and persistence tests.

### Added
- **Interactive console application** (`Main`, `presentation/ConsoleUI`), started with `./run.sh` / `run.bat`:
  - arrow-key menus, task pickers, Tab completion and input history (`RawTerminal`, Linux/macOS, JDK only via `stty`);
  - a plain numbered mode (`LineTerminal`) for Windows, IDEs and tests.
- **`DataFile`** (persistence): reads and writes the file header (`# v1`, `# next-id: N`, `# columns: ...`) shared by all three repositories.
- **`IdCounter`** (persistence) and `nextId()` on `TaskRepository`, `UserRepository`, `CategoryRepository`:
  - ids come from a counter stored in each file;
  - they are unique across users and never reused after a delete or a restart.
- **`view-data.sh`**: shows `users.dat`, `categories.dat` and `tasks.dat` as aligned tables.
- **`PersistenceTest`** (10 tests): data survives a restart, exact file format, no id reuse, two users, old files, error cases (unknown version, invalid counter, malformed line).
- **`ConsoleUITest`, `RawTerminalTest`** (5 + 15 tests): scripted UI sessions and key decoding.

### Changed
- `TaskService`, `CategoryService` and `AuthService` take new ids from `repository.nextId()` instead of `IdGenerator.getNextId(...)`.
- Skipped lines in data files are reported with their line number (data-model.md, Rule 5).
- `README.md`: how to run the app and the tests, where the data is stored, the file format, and how to view the data. Also a new Assignment 7 section and an updated project structure.
- `docs/diagrams/data model/data-model.md` §5: documents the `# columns:` header line.

### Fixed
- **Data loss with several users.** New task and category ids were computed from the current user's records only. The second user's first task therefore also got `T1001`, and saving it replaced the first user's task in `tasks.dat`. Categories had the same problem.
- **Reused ids.** The id of a deleted last record was given out again (`max(id) + 1`).
- **`FileCategoryRepository.delete(Category)`** did nothing.

### Compatibility
Data files written by earlier versions (only `# v1`, no counter) still load. The counter starts after the highest stored id, and the new header is written on the next save.

### Test result
`./test.sh` → `100 passed, 0 failed, 100 total`

### Contributors
<!-- Fill in who did what before submitting. -->
- Matin Habibi — …
- Amir Hossein Yazdanparast — …
- Pedram Merrikh — …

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
