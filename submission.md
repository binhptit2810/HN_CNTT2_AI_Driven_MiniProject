# PHIẾU NỘP BÀI – HACKATHON 01 (150 PHÚT)

- **Mã đề:** 01
- **Họ và tên:** Đặng Thanh Bình
- **Lớp:** HN-CNTT2 (Mã SV: HN-PTIT-255)
- **Link repository GitHub:** https://github.com/binhptit2810/HN_CNTT2_AI_Driven_MiniProject.git
- **Hệ điều hành:** Windows
- **Phiên bản Java, Gradle, Node:** Java 23.0.2 (Gradle toolchain Java 17), Gradle 8.14.3, Node.js v22.18.0 (npm 10.9.3)

---

## 1. Tóm tắt quy trình AI-Driven & Tài liệu trong repository
Liệt kê đường dẫn các tệp quy ước, phân tích/đặc tả và kế hoạch bạn đã tạo trong repository:

```text
- AGENTS.md: Quy ước dự án cụ thể, kiểm chứng được cho AI agent (cấm mở/commit .env, không sửa sample-agent.diff, chuẩn ngày TODAY=2026-12-20, mã lỗi 400/404/409 với JSON {"error":"..."}, tách sức chứa SMALL/LARGE, kỷ luật commit và rà soát diff).
- docs/SPEC.md: Tài liệu đặc tả yêu cầu chức năng Vấn đề 1–3, thiết kế mở rộng bảng MySQL (stays, reschedule_logs), hợp đồng API, ma trận trường hợp biên (edge cases) và phạm vi không làm (Out of Scope).
- docs/PLAN.md: Kế hoạch chia nhỏ công việc theo 4 giai đoạn (Baseline & Docs -> Backend & Unit Test -> Frontend React & Build -> Kiểm chứng thật MySQL & Phản biện diff) kèm tiêu chí kiểm chứng từng bước.
```

---

## 2. Bằng chứng chạy thật – Vấn đề 1 (Quản lý đơn cốt lõi: Danh sách, Lọc, Tạo đơn, Huỷ đơn)
Dán đầu vào và kết quả chạy thực tế (cả ca thành công lẫn ca lỗi biên như tìm `" milo "`, trạng thái sai, đầy 4 chuồng, huỷ đơn đã huỷ):

```text
# Môi trường chạy thật: MySQL pawcare_db nạp từ database/init.sql (9 đơn mẫu), Backend Spring Boot cổng 8080 với PAWCARE_TODAY=2026-12-20
[GET http://localhost:8080/api/health] => HTTP 200
{"ok":true,"today":"2026-12-20"}

# 1. Xem danh sách toàn bộ đơn (sắp xếp tăng dần theo id 1..9)
[GET http://localhost:8080/api/stays] => HTTP 200
[{"id":1,"petName":"Milo",...,"status":"BOOKED"}, ..., {"id":9,"petName":"Xoai",...,"status":"BOOKED"}] (9 records)

# 2. Lọc theo tên thú cưng " milo " (cắt khoảng trắng hai đầu, không phân biệt hoa/thường)
[GET http://localhost:8080/api/stays?petName=%20milo%20] => HTTP 200
[{"id":1,"petName":"Milo","ownerName":"Nguyen Minh Anh","kennelType":"SMALL","checkInDate":"2026-12-25","nights":2,"totalPrice":400000,"status":"BOOKED","rescheduleCount":0,"totalFee":0,"discount":0,"finalAmount":null,"loyaltyCode":null}]

# 3. Lọc theo trạng thái không hợp lệ -> 400
[GET http://localhost:8080/api/stays?status=INVALID] => HTTP 400
{"error":"Invalid status filter. Allowed values: BOOKED, CANCELLED, COMPLETED"}

# 4. Tạo đơn mới hợp lệ (LARGE 3 đêm = 250.000 * 3 = 750.000) -> 201
[POST http://localhost:8080/api/stays]
Body: {"petName":"Corgi","ownerName":"Nguyen Van An","kennelType":"LARGE","checkInDate":"2026-12-24","nights":3}
=> HTTP 201
{"id":10,"petName":"Corgi","ownerName":"Nguyen Van An","kennelType":"LARGE","checkInDate":"2026-12-24","nights":3,"totalPrice":750000,"status":"BOOKED","rescheduleCount":0,"totalFee":0,"discount":0,"finalAmount":null,"loyaltyCode":null}

# 5. Tạo đơn với ngày lịch không tồn tại (2026-02-31) -> 400
[POST http://localhost:8080/api/stays]
Body: {"petName":"BadDate","ownerName":"Test","kennelType":"SMALL","checkInDate":"2026-02-31","nights":2}
=> HTTP 400
{"error":"Invalid checkInDate: expected a valid calendar date in YYYY-MM-DD format"}

# 6. Tạo đơn với ngày nhận chuồng trước TODAY (2026-12-19) -> 400
[POST http://localhost:8080/api/stays]
Body: {"petName":"Past","ownerName":"Test","kennelType":"SMALL","checkInDate":"2026-12-19","nights":2}
=> HTTP 400
{"error":"checkInDate cannot be before today (2026-12-20)"}

# 7. Tạo đơn SMALL vào ngày 2026-12-26 (đã đủ 4 đơn SMALL BOOKED) -> 409
[POST http://localhost:8080/api/stays]
Body: {"petName":"Full","ownerName":"Test","kennelType":"SMALL","checkInDate":"2026-12-26","nights":1}
=> HTTP 409
{"error":"Kennel capacity full for SMALL on 2026-12-26"}

# 8. Huỷ đơn #10 đang BOOKED -> 200 (chỉ đổi status sang CANCELLED, giữ nguyên dòng trong MySQL)
[POST http://localhost:8080/api/stays/10/cancel] => HTTP 200
{"id":10,"petName":"Corgi","ownerName":"Nguyen Van An","kennelType":"LARGE","checkInDate":"2026-12-24","nights":3,"totalPrice":750000,"status":"CANCELLED","rescheduleCount":0,"totalFee":0,"discount":0,"finalAmount":null,"loyaltyCode":null}

# 9. Huỷ đơn đã CANCELLED (#4), đã COMPLETED (#5) -> 409; đơn không tồn tại (#999) -> 404
[POST http://localhost:8080/api/stays/4/cancel] => HTTP 409
{"error":"Only BOOKED stays can be cancelled"}
[POST http://localhost:8080/api/stays/5/cancel] => HTTP 409
{"error":"Only BOOKED stays can be cancelled"}
[POST http://localhost:8080/api/stays/999/cancel] => HTTP 404
{"error":"Stay not found: 999"}
```

---

## 3. Bằng chứng chạy thật – Vấn đề 2 (Đổi ngày nhận chuồng & Lịch sử đổi lịch)
Dán đầu vào và kết quả chạy thực tế (phí 0%, phí 15%, phí 30%, chặn lần 3, chặn đầy 4 chỗ cùng loại, lịch sử đổi):

```text
# 1. Đổi lịch báo trước >= 3 ngày (Đơn #1 Milo, 2026-12-25 -> 2026-12-27, báo trước 5 ngày -> phí 0%)
[POST http://localhost:8080/api/stays/1/reschedule] Body: {"newDate":"2026-12-27"}
=> HTTP 200
{"stay":{"id":1,"petName":"Milo","ownerName":"Nguyen Minh Anh","kennelType":"SMALL","checkInDate":"2026-12-27","nights":2,"totalPrice":400000,"status":"BOOKED","rescheduleCount":1,"totalFee":0,"discount":0,"finalAmount":null,"loyaltyCode":null},"fee":0,"history":[{"id":1,"stayId":1,"oldDate":"2026-12-25","newDate":"2026-12-27","daysBefore":5,"fee":0,"rescheduledOn":"2026-12-20"}]}

# 2. Đổi lịch báo trước 1-2 ngày (Đơn #2 Bong, 2026-12-22 -> 2026-12-29, báo trước 2 ngày -> phí 15% * 600.000 = 90.000)
[POST http://localhost:8080/api/stays/2/reschedule] Body: {"newDate":"2026-12-29"}
=> HTTP 200
{"stay":{"id":2,"petName":"Bong","ownerName":"Tran Quoc Bao","kennelType":"SMALL","checkInDate":"2026-12-29","nights":3,"totalPrice":600000,"status":"BOOKED","rescheduleCount":1,"totalFee":90000,"discount":0,"finalAmount":null,"loyaltyCode":null},"fee":90000,"history":[{"id":2,"stayId":2,"oldDate":"2026-12-22","newDate":"2026-12-29","daysBefore":2,"fee":90000,"rescheduledOn":"2026-12-20"}]}

# 3. Đổi lịch ngay trong ngày nhận chuồng (0 ngày) & tách riêng sức chứa SMALL/LARGE
# (Đơn #3 Lucky LARGE, 2026-12-20 -> 2026-12-26 nơi SMALL đã đầy 4/4 nhưng LARGE còn 0/4 -> phí 30% * 500.000 = 150.000)
[POST http://localhost:8080/api/stays/3/reschedule] Body: {"newDate":"2026-12-26"}
=> HTTP 200
{"stay":{"id":3,"petName":"Lucky","ownerName":"Le Thu Ha","kennelType":"LARGE","checkInDate":"2026-12-26","nights":2,"totalPrice":500000,"status":"BOOKED","rescheduleCount":1,"totalFee":150000,"discount":0,"finalAmount":null,"loyaltyCode":null},"fee":150000,"history":[{"id":3,"stayId":3,"oldDate":"2026-12-20","newDate":"2026-12-26","daysBefore":0,"fee":150000,"rescheduledOn":"2026-12-20"}]}

# 4. Đổi lần 2 cho Đơn #1 thành công, chặn lần 3 -> 409
[POST http://localhost:8080/api/stays/1/reschedule] Body: {"newDate":"2026-12-28"}
=> HTTP 200 (rescheduleCount=2, history gồm 2 bản ghi)
[POST http://localhost:8080/api/stays/1/reschedule] Body: {"newDate":"2026-12-30"}
=> HTTP 409
{"error":"Maximum reschedule limit (2) reached"}

# 5. Chặn đổi đơn SMALL (#2) sang ngày 2026-12-26 đã đầy 4 chuồng SMALL -> 409
[POST http://localhost:8080/api/stays/2/reschedule] Body: {"newDate":"2026-12-26"}
=> HTTP 409
{"error":"Kennel capacity full for SMALL on 2026-12-26"}

# 6. Chặn ngày trùng ngày cũ, ngày quá khứ -> 400; đơn CANCELLED (#4) -> 409
[POST http://localhost:8080/api/stays/2/reschedule] Body: {"newDate":"2026-12-29"}
=> HTTP 400 {"error":"newDate must be different from current checkInDate"}
[POST http://localhost:8080/api/stays/2/reschedule] Body: {"newDate":"2026-12-19"}
=> HTTP 400 {"error":"newDate cannot be before today (2026-12-20)"}
[POST http://localhost:8080/api/stays/4/reschedule] Body: {"newDate":"2026-12-29"}
=> HTTP 409 {"error":"Only BOOKED stays can be rescheduled"}

# 7. Truy vấn lịch sử đổi lịch lưu bền vững trong bảng reschedule_logs (MySQL)
[GET http://localhost:8080/api/stays/1/history] => HTTP 200
{"stay":{"id":1,"petName":"Milo",...,"checkInDate":"2026-12-28","rescheduleCount":2,"totalFee":0,...},"history":[{"id":1,"stayId":1,"oldDate":"2026-12-25","newDate":"2026-12-27","daysBefore":5,"fee":0,"rescheduledOn":"2026-12-20"},{"id":4,"stayId":1,"oldDate":"2026-12-27","newDate":"2026-12-28","daysBefore":7,"fee":0,"rescheduledOn":"2026-12-20"}]}
```

---

## 4. Bằng chứng chạy thật – Vấn đề 3 (Hoàn tất đơn với PAW10 & Báo cáo theo ngày)
Dán đầu vào và kết quả chạy thực tế (hoàn tất đơn #2 có PAW10, từ chối mã sai/đơn 1 đêm, báo cáo ngày 2026-12-29 & 2026-12-26):

```text
# 1. Từ chối dùng PAW10 cho đơn dưới 2 đêm (Đơn #6 Su, 1 đêm) -> 400
[POST http://localhost:8080/api/stays/6/complete] Body: {"loyaltyCode":"PAW10"}
=> HTTP 400
{"error":"Loyalty code PAW10 requires at least 2 nights"}

# 2. Từ chối mã ưu đãi không hợp lệ -> 400
[POST http://localhost:8080/api/stays/2/complete] Body: {"loyaltyCode":"WRONG50"}
=> HTTP 400
{"error":"Invalid loyalty code: WRONG50"}

# 3. Hoàn tất đơn #2 (Bong, 3 đêm, totalPrice=600.000, totalFee=90.000) với mã PAW10
# discount = 10% * 600.000 = 60.000 (<= trần 100.000); finalAmount = 600.000 + 90.000 - 60.000 = 630.000
[POST http://localhost:8080/api/stays/2/complete] Body: {"loyaltyCode":"PAW10"}
=> HTTP 200
{"id":2,"petName":"Bong","ownerName":"Tran Quoc Bao","kennelType":"SMALL","checkInDate":"2026-12-29","nights":3,"totalPrice":600000,"status":"COMPLETED","rescheduleCount":1,"totalFee":90000,"discount":60000,"finalAmount":630000,"loyaltyCode":"PAW10"}

# 4. Chặn huỷ và đổi lịch sau khi đơn đã COMPLETED -> 409
[POST http://localhost:8080/api/stays/2/cancel] => HTTP 409
{"error":"Only BOOKED stays can be cancelled"}
[POST http://localhost:8080/api/stays/2/reschedule] Body: {"newDate":"2026-12-30"} => HTTP 409
{"error":"Only BOOKED stays can be rescheduled"}

# 5. Báo cáo công suất & doanh thu ngày 2026-12-29 (có 1 đơn COMPLETED là Bong #2)
[GET http://localhost:8080/api/reports/daily?date=2026-12-29] => HTTP 200
{"date":"2026-12-29","capacity":{"SMALL":{"used":0,"available":4,"max":4},"LARGE":{"used":0,"available":4,"max":4}},"revenue":{"completedCount":1,"baseRevenue":600000,"totalRescheduleFee":90000,"totalDiscount":60000,"netRevenue":630000}}

# 6. Báo cáo công suất & doanh thu ngày 2026-12-26 (SMALL 4/4 đầy, LARGE 1/4 là Lucky #3)
[GET http://localhost:8080/api/reports/daily?date=2026-12-26] => HTTP 200
{"date":"2026-12-26","capacity":{"SMALL":{"used":4,"available":0,"max":4},"LARGE":{"used":1,"available":3,"max":4}},"revenue":{"completedCount":0,"baseRevenue":0,"totalRescheduleFee":0,"totalDiscount":0,"netRevenue":0}}

# 7. Từ chối ngày sai lịch hoặc thiếu tham số date -> 400
[GET http://localhost:8080/api/reports/daily?date=2026-02-31] => HTTP 400
{"error":"Invalid date: expected a valid calendar date in YYYY-MM-DD format"}
[GET http://localhost:8080/api/reports/daily] => HTTP 400
{"error":"date is required (YYYY-MM-DD)"}
```

---

## 5. Phản biện mã agent – Vấn đề 4 (`sample-agent.diff`)

| STT | Vị trí / Đoạn mã lỗi | Hậu quả khi chạy thực tế | Cách sửa đúng |
|---|---|---|---|
| 1 | `StayService.cancelStay()` (dòng 9–11 trong `sample-agent.diff`): Agent đã xoá đoạn kiểm tra `if (stay.getStatus() != StayStatus.BOOKED) { throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be cancelled"); }`. | Cho phép huỷ lại đơn đã `CANCELLED` (trả `200` thay vì `409`), và nghiêm trọng hơn là cho phép chuyển đơn đã `COMPLETED` (như đơn #5 Max đã chốt thanh toán) về `CANCELLED`, làm sai lệch toàn bộ doanh thu thực thu và phá vỡ quy tắc vòng đời trạng thái đơn. | Khôi phục kiểm tra trạng thái trước khi cập nhật: `if (stay.getStatus() != StayStatus.BOOKED) { throw new ApiException(HttpStatus.CONFLICT, "Only BOOKED stays can be cancelled"); }`. |
| 2 | `StayService.rescheduleStay()` (dòng 27–30 trong `sample-agent.diff`): `long usedCapacity = stayRepository.countByCheckInDateAndStatus(newDate, StayStatus.BOOKED);` không truyền `stay.getKennelType()`. | Đếm gộp cả chuồng `SMALL` và `LARGE` vào cùng giới hạn `MAX_CAPACITY_PER_TYPE = 4`. Ví dụ ngày `2026-12-26` đã có 4 đơn `SMALL` và 0 đơn `LARGE`: khi đổi lịch đơn #3 Lucky (`LARGE`) sang `2026-12-26` sẽ bị chặn nhầm lỗi `409` dù cả 4 chuồng `LARGE` đều đang trống. | Đếm sức chứa tách riêng theo loại chuồng: `stayRepository.countByCheckInDateAndKennelTypeAndStatus(newDate, stay.getKennelType(), StayStatus.BOOKED)`. |
| 3 | `StayService.rescheduleStay()` (dòng 32–35 & 41 trong `sample-agent.diff`): Tính `long daysBefore = ChronoUnit.DAYS.between(stay.getCheckInDate(), newDate);` (khoảng cách giữa ngày cũ và ngày mới) thay vì từ `TODAY` đến ngày nhận chuồng cũ; đồng thời thiếu chặn `newDate < TODAY` (`400`), `newDate == oldDate` (`400`), đơn quá ngày nhận chuồng `daysBefore < 0` (`409`) và không lưu lịch sử đổi lịch (trả `List.of()` ở dòng 41). | Tính sai hoàn toàn phí đổi lịch: ví dụ đơn #3 Lucky nhận chuồng đúng hôm nay (`2026-12-20`) đổi sang `2026-12-26` phải chịu phí `30%` (150.000 đ, báo trước 0 ngày) nhưng công thức lỗi tính ra `6 ngày` nên miễn phí `0 đ`, gây thất thoát doanh thu; ngoài ra cho phép đổi sang ngày quá khứ/trùng ngày cũ và mất toàn bộ lịch sử đổi lịch trong MySQL. | Tính `long daysBefore = ChronoUnit.DAYS.between(today, stay.getCheckInDate());`; kiểm tra `newDate.isBefore(today)` và `newDate.equals(stay.getCheckInDate())` -> `400`, `daysBefore < 0` -> `409`; lưu bản ghi `RescheduleLog` vào bảng `reschedule_logs` và trả về danh sách lịch sử thật từ `rescheduleLogRepository.findByStayIdOrderByIdAsc(stayId)`. |

---

## 6. Rà soát thay đổi, Build React & Lịch sử Git
Dán kết quả `git log --oneline`, `git diff --stat` (hoặc `git log --stat -n 3`), `git status` và kết quả `npm run build` ở `frontend/`:

```text
=== git log --oneline (trước commit hoàn thiện submission.md) ===
10d87fd feat(frontend): connect React UI to stay management, rescheduling, completion, and daily report APIs
7b9c86c feat(backend): implement stay management, rescheduling, completion, and daily report APIs
f3d9a25 docs: add agent rules, functional specification, and implementation plan
fe22284 chore: initial starter kit baseline

=== git diff --stat fe22284..10d87fd ===
 AGENTS.md                                          |  28 ++
 docs/PLAN.md                                       |  30 ++
 docs/SPEC.md                                       | 104 +++++
 .../com/pawcare/controller/ReportController.java   |  25 ++
 .../com/pawcare/controller/StayController.java     |  67 +++
 .../java/com/pawcare/dto/CompleteStayRequest.java  |   3 +
 .../java/com/pawcare/dto/CreateStayRequest.java    |   8 +
 .../java/com/pawcare/dto/DailyReportResponse.java  |  16 +
 .../java/com/pawcare/dto/RescheduleRequest.java    |   3 +
 .../java/com/pawcare/dto/RescheduleResponse.java   |   7 +
 .../java/com/pawcare/dto/StayHistoryResponse.java  |   7 +
 .../java/com/pawcare/exception/ApiException.java   |  16 +
 .../pawcare/exception/GlobalExceptionHandler.java  |  40 ++
 .../main/java/com/pawcare/model/KennelType.java    |  16 +
 .../main/java/com/pawcare/model/RescheduleLog.java | 109 +++++
 .../src/main/java/com/pawcare/model/Stay.java      | 162 +++++++
 .../src/main/java/com/pawcare/model/StayStatus.java|   7 +
 .../repository/RescheduleLogRepository.java        |  10 +
 .../com/pawcare/repository/StayRepository.java     |  27 ++
 .../main/java/com/pawcare/service/StayService.java | 316 ++++++++++++++
 .../java/com/pawcare/service/StayServiceTest.java  | 244 +++++++++++
 pawcare-clinic/frontend/src/App.jsx                | 480 ++++++++++++++++++---
 pawcare-clinic/frontend/src/styles.css             |  62 ++-
 23 files changed, 1729 insertions(+), 58 deletions(-)
(Đã rà soát: không sửa sample-agent.diff, không sửa database/init.sql, không commit .env, backend/build/, backend/.gradle/, frontend/node_modules/, frontend/dist/.)

=== npm run build (pawcare-clinic/frontend) ===
> pawcare-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
✓ 31 modules transformed.
dist/index.html                   0.42 kB │ gzip:  0.28 kB
dist/assets/index-CieKC3Lc.css    1.91 kB │ gzip:  0.77 kB
dist/assets/index-zExFPbyo.js   153.70 kB │ gzip: 48.94 kB
✓ built in 504ms

=== gradle test (pawcare-clinic/backend) ===
> Task :test
BUILD SUCCESSFUL in 15s

=== git status ===
On branch main
nothing to commit, working tree clean
```
