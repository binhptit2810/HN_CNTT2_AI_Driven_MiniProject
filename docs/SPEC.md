# PawCare Clinic – Functional Specification & Edge Cases

## 1. System Overview
`pawcare-clinic` is an internal pet boarding management web application:
- **Backend**: Java 17+, Spring Boot 3.3.5 (Gradle), MySQL 8, port `8080`.
- **Frontend**: React 18 + Vite 5, port `5173` (proxies `/api` to `http://localhost:8080`).
- **System Date**: `TODAY = 2026-12-20` (configured via `PAWCARE_TODAY`).

## 2. Database Schema Extension
Existing table `stays` (from `database/init.sql`) is extended via JPA/Hibernate (`ddl-auto=update`) with default-safe columns:
- `reschedule_count INT NOT NULL DEFAULT 0`
- `total_fee INT NOT NULL DEFAULT 0`
- `discount INT NOT NULL DEFAULT 0`
- `final_amount INT NULL`
- `loyalty_code VARCHAR(50) NULL`

New table `reschedule_logs` (already handled in `init.sql` via `DROP TABLE IF EXISTS reschedule_logs;`):
- `id BIGINT AUTO_INCREMENT PRIMARY KEY`
- `stay_id BIGINT NOT NULL` (FK -> `stays.id`)
- `old_date DATE NOT NULL`
- `new_date DATE NOT NULL`
- `days_before INT NOT NULL`
- `fee INT NOT NULL`
- `rescheduled_on DATE NOT NULL`

## 3. API Specification & Business Rules

### 3.1 Problem 1 – Core Stay Management
1. **`GET /api/stays?petName=&status=`**
   - Returns list of stays ordered by `id ASC`.
   - `petName`: trim leading/trailing spaces; case-insensitive partial match (`LIKE %...%`). Blank/absent = no filter.
   - `status`: optional; if provided and non-blank, must be one of `BOOKED`, `CANCELLED`, `COMPLETED`. Otherwise return `400 { "error": "..." }`.

2. **`POST /api/stays`**
   - Body: `{ "petName": string, "ownerName": string, "kennelType": "SMALL"|"LARGE", "checkInDate": "YYYY-MM-DD", "nights": int }`
   - Validation (`400`):
     - `petName`, `ownerName` required, non-blank (trimmed before save).
     - `kennelType` must be `SMALL` (200,000 VND/night) or `LARGE` (250,000 VND/night).
     - `checkInDate` must match strict `YYYY-MM-DD`, be a valid calendar date (e.g., `2026-02-31` rejected), and `>= TODAY`.
     - `nights` must be an integer between `1` and `30` inclusive.
   - Capacity (`409`): max `4` `BOOKED` stays on `checkInDate` for the same `kennelType` (`SMALL` and `LARGE` independent).
   - Output (`201`): created `Stay` with `totalPrice = pricePerNight * nights`, `status = BOOKED`, `rescheduleCount = 0`, `totalFee = 0`, `discount = 0`.

3. **`POST /api/stays/{id}/cancel`**
   - Missing stay -> `404`.
   - `status != BOOKED` -> `409`.
   - Updates `status = CANCELLED` (never deletes row), returns `200` with updated `Stay`.

### 3.2 Problem 2 – Rescheduling & History
4. **`POST /api/stays/{id}/reschedule`**
   - Body: `{ "newDate": "YYYY-MM-DD" }`
   - Missing stay -> `404`.
   - `status != BOOKED` -> `409`.
   - `newDate` invalid format, invalid calendar date, `< TODAY`, or `== stay.checkInDate` -> `400`.
   - `daysBefore = DAYS.between(TODAY, stay.checkInDate)`:
     - `< 0` (past check-in date) -> `409`.
     - `>= 3` -> `fee = 0`.
     - `1` or `2` -> `fee = Math.round(totalPrice * 0.15)`.
     - `0` -> `fee = Math.round(totalPrice * 0.30)`.
   - `rescheduleCount >= 2` -> `409`.
   - Capacity on `newDate` for `stay.kennelType` (`BOOKED`) `>= 4` -> `409`.
   - Transactional update: set `checkInDate = newDate`, increment `rescheduleCount`, add `fee` to `totalFee`, insert `reschedule_logs` record.
   - Output (`200`): `{ "stay": {...}, "fee": int, "history": [...] }`.

5. **`GET /api/stays/{id}/history`**
   - Missing stay -> `404`.
   - Output (`200`): `{ "stay": {...}, "history": [...] }` ordered by `id ASC`.

### 3.3 Problem 3 – Completion with Loyalty Code & Daily Report
6. **`POST /api/stays/{id}/complete`**
   - Body (optional): `{ "loyaltyCode": "PAW10" }`
   - Missing stay -> `404`.
   - `status != BOOKED` -> `409`.
   - Loyalty code validation (`400`):
     - Empty/null -> `discount = 0`.
     - `"PAW10"`: requires `nights >= 2`; otherwise `400`. `discount = min(Math.round(totalPrice * 0.10), 100000)`.
     - Any other value -> `400`.
   - `finalAmount = totalPrice + totalFee - discount`.
   - Sets `status = COMPLETED`, persists `discount`, `finalAmount`, `loyaltyCode`, returns `200` with updated `Stay`.

7. **`GET /api/reports/daily?date=YYYY-MM-DD`**
   - Missing, blank, or invalid calendar `date` -> `400`.
   - Output (`200`):
     - `date`
     - `capacity`: `{ "SMALL": { "used", "available", "max": 4 }, "LARGE": { "used", "available", "max": 4 } }` (only `BOOKED` stays on `date`)
     - `revenue`: `{ "completedCount", "baseRevenue", "totalRescheduleFee", "totalDiscount", "netRevenue" }` (only `COMPLETED` stays with `checkInDate == date`; if legacy seed row has null `finalAmount`, fallback to `totalPrice + totalFee - discount`).

## 4. Edge Cases Matrix
- Search `" milo "` -> matches `Milo` (case-insensitive + trimmed).
- Status filter `"PENDING"` -> `400`.
- Create stay with `2026-02-31`, `2026-12-19`, `nights = 0`, `nights = 31` -> `400`.
- Create `SMALL` stay on `2026-12-26` (already 4 `SMALL` `BOOKED`) -> `409`; creating `LARGE` stay on `2026-12-26` -> `201`.
- Cancel `CANCELLED` (#4) or `COMPLETED` (#5) -> `409`; cancel #999 -> `404`.
- Reschedule #1 (`2026-12-25`, 5 days ahead) -> `fee = 0`; #2 (`2026-12-22`, 2 days ahead, 600k) -> `fee = 90,000`; #3 (`2026-12-20`, 0 days ahead, 500k) -> `fee = 150,000`.
- Reschedule #3 (`LARGE`) to `2026-12-26` (4 `SMALL`, 0 `LARGE`) -> succeeds (`200`), proving separate kennel capacity.
- 3rd reschedule on same stay -> `409`.
- `PAW10` on stay with `nights = 1` -> `400`; `PAW10` on stay with `totalPrice = 1,500,000` (6 nights LARGE) -> `discount` capped at `100,000`.
- Reschedule or cancel after `COMPLETED` -> `409`.

## 5. Out of Scope
- User authentication / role-based access control.
- Online payment gateway integration.
- Multi-day kennel occupancy across stay duration (capacity rule is explicitly per `checkInDate` per `kennelType`).
- Editing pet/owner details after creation or deleting stay records.
