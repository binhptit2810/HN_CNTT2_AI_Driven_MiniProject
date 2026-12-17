# PawCare Clinic – Implementation Plan

## Phase 1: Baseline & Documentation
- Initialize Git repository with untouched starter kit as baseline commit.
- Create `AGENTS.md`, `docs/SPEC.md`, and `docs/PLAN.md`.
- **Verification**: `git log --oneline` shows baseline commit; `git status` shows no `.env` or build folders tracked.

## Phase 2: Backend Architecture & Problem 1–3 Implementation
- Model layer: `KennelType`, `StayStatus`, `Stay`, `RescheduleLog`.
- Repository layer: `StayRepository`, `RescheduleLogRepository`.
- Exception layer: `ApiException`, `GlobalExceptionHandler` returning `{ "error": "..." }` for 400/404/409 and malformed JSON/query params.
- DTO layer: `CreateStayRequest`, `RescheduleRequest`, `CompleteStayRequest`, `RescheduleResponse`, `StayHistoryResponse`, `DailyReportResponse`.
- Service layer: `StayService` with strict ISO date parsing (`ResolverStyle.STRICT`), `PAWCARE_TODAY` injection, transactional reschedule/complete/cancel, and daily report calculation.
- Controller layer: `StayController`, `ReportController`.
- **Verification**: `./gradlew test` (or Gradle `test`) with comprehensive MockMvc / Spring Boot tests covering all happy paths and edge cases.

## Phase 3: React Frontend Integration & Build
- Wire `App.jsx` to all backend endpoints:
  - Create stay form with instant error/success banners.
  - Stay list table with pet name + status filter, formatted currency, discount/finalAmount display, and per-row actions (`Đổi lịch`, `Hoàn tất`, `Huỷ đơn`, `Lịch sử`).
  - Interactive modals/panels for Reschedule (with date picker & history display), Complete (with optional `PAW10` loyalty code), and Reschedule History viewer.
  - Daily Capacity & Revenue Report panel showing `SMALL`/`LARGE` used & available slots and all 4 revenue metrics + completed count.
- **Verification**: `npm run build` in `pawcare-clinic/frontend` passes with zero errors.

## Phase 4: Real MySQL End-to-End Verification & Problem 4 Review
- Reset `pawcare_db` with `database/init.sql`, start Spring Boot backend with `PAWCARE_TODAY=2026-12-20`.
- Execute real HTTP requests covering all Problem 1, 2, and 3 happy paths and boundary error cases, recording exact inputs and responses.
- Analyze `sample-agent.diff` for the 3 critical bugs, real-world impact, and exact fixes.
- Populate `submission.md` with verified evidence, diff review, `npm run build` output, and Git audit (`git log --oneline`, `git diff --stat`, `git status`).
- **Verification**: `git status` clean, `>= 3` clear commits, `.env` never tracked, `sample-agent.diff` unmodified.
