# PawCare Clinic – AI Agent Project Rules

These rules govern all AI-assisted development in this repository. Every rule is concrete and verifiable.

## 1. Security & Immutable Files
- **NEVER** read, print, log, modify, or commit `pawcare-clinic/.env`.
- **NEVER** modify `sample-agent.diff` (read-only input for Problem 4 review).
- **NEVER** commit build artifacts or dependencies (`backend/build/`, `backend/.gradle/`, `frontend/node_modules/`, `frontend/dist/`).
- **NEVER** hardcode database passwords in source files or documentation; use environment variables (`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `PAWCARE_TODAY`).

## 2. System Conventions
- Default system date is `TODAY = 2026-12-20`, read from `PAWCARE_TODAY` (`pawcare.today` in `application.properties`). Do not alter this default.
- All new files, classes, methods, variables, API paths, JSON fields, and MySQL columns must use clear, meaningful English names.
- Keep `pawcare-clinic/database/init.sql` compatible with the 9 official grading seed records.

## 3. Backend Validation & Error Contract
- All error responses must return JSON `{ "error": "<clear message>" }` with the exact HTTP status code:
  - `400 Bad Request`: invalid/missing fields, invalid enum/status filter, invalid calendar date (use `DateTimeFormatter.ofPattern("uuuu-MM-dd").withResolverStyle(ResolverStyle.STRICT)`), past check-in/new date (`< TODAY`), `newDate == oldDate`, `nights < 1` or `nights > 30`, invalid loyalty code, or `PAW10` used on `< 2` nights.
  - `404 Not Found`: stay ID does not exist.
  - `409 Conflict`: invalid state transition (cancelling/rescheduling/completing non-`BOOKED` stay), capacity full (`>= 4` `BOOKED` stays for the same `kennelType` and `checkInDate`), reschedule limit reached (`>= 2`), or rescheduling a stay whose old `checkInDate < TODAY`.
- Kennel capacity (`MAX = 4` per day) must ALWAYS be counted per `kennelType` (`SMALL` and `LARGE` separately) for `status = BOOKED` only.
- Fee and discount rounding must use integer rounding (`Math.round(...)`).

## 4. Verification & Git Discipline
- Keep an untouched baseline commit before any feature work, followed by logical commits per milestone (`>= 3` commits).
- Every backend rule and edge case must be verified with actual execution (automated tests + real HTTP calls against MySQL), never by assumption.
- Run `npm run build` in `pawcare-clinic/frontend` and verify zero errors before final commit.
- Review `git diff --stat` and `git status` before every commit to prevent out-of-scope edits or leaked files.
