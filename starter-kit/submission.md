# PHIẾU NỘP BÀI – HACKATHON 01

- **Mã đề:** 09
- **Họ và tên:** Dương Đức Lộc
- **Lớp:** CNTT4
- **Link repository GitHub:** https://github.com/loccloccc/HN-KS24-CNTT4_AIDD_Hackathon01
- **Hệ điều hành:** Windows
- **Phiên bản Java, Node.js:** Java runtime 25.0.5.1; Node.js v26.13.1; npm 11.20.0 (dự án backend khai báo Java 17).

---

## 1. Tài liệu chuẩn bị trước khi giao việc cho agent (mục 4.5)

Ghi đường dẫn các tệp quy ước dự án, đặc tả và kế hoạch trong repository (giảng viên chấm trực tiếp trên các tệp này). Ghi rõ tệp và mục chứa quyết định của bạn về trường hợp xuất kho khi không đủ tồn kho (mục 4.3):

```text
- Quy ước dự án: starter-kit/AGENTS.md
- Đặc tả nghiệp vụ: starter-kit/docs/specs/stockroom.md
- Kế hoạch triển khai: starter-kit/docs/plans/stockroom.md
- Quyết định trường hợp xuất kho khi không đủ tồn kho (mục 4.3): Tại starter-kit/docs/specs/stockroom.md — Mục 8.1 ("Tồn kho không đủ tại thời điểm xuất kho"): trả về HTTP 409 Conflict, không trừ tồn kho một phần và giữ nguyên trạng thái APPROVED (bọc trong @Transactional).
```

---

## 2. Bằng chứng chạy thật – mục 4.1 (Tạo yêu cầu, lọc theo tháng, duyệt)

Ghi đầu vào và kết quả chạy thật: ca thành công và ca lỗi (VD: tạo yêu cầu sai quy cách, lọc tháng `2026-12`, tháng sai, duyệt yêu cầu đã qua ngày cần, duyệt yêu cầu không tồn tại).

```shell
# Khởi tạo lại CSDL mẫu init.sql, chạy Backend (.\gradlew.bat bootRun) và gọi API trên http://localhost:8080/api
POST /api/requests {"materialId":2,"departmentName":"Phong Sales","neededDate":"2026-12-25","quantity":25}
POST /api/requests {"materialId":2,"departmentName":"Phong Sales","neededDate":"2026-12-25","quantity":30}
GET  /api/requests?month=2026-12&status=APPROVED
GET  /api/requests?month=2026-13
POST /api/requests/1/approve
POST /api/requests/3/approve
POST /api/requests/999/approve
```

```text
[4.1 Create bad packSize] 400 {"error":"quantity must be a multiple of the pack size (10)"}
[4.1 Create valid packSize] 201 {"request":{"id":23,"material":{"id":2,"name":"But bi Thien Long","category":"OFFICE","unit":"cay","packSize":10,"unitPrice":4000,"stockQuantity":300},"departmentName":"Phong Sales","neededDate":"2026-12-25","quantity":30,"unitPrice":4000,"baseAmount":120000,"status":"PENDING","modifyCount":0,"addedAmount":0,"deliveryType":null,"handlingFee":0,"deliveryFee":0,"totalAmount":0,"issuedDate":null}}
[4.1 Filter 2026-12 APPROVED] 200 ids=[4,5,8]
[4.1 Filter bad month] 400 {"error":"month is not a valid month"}
[4.1 Approve #1 (today)] 200 status=APPROVED
[4.1 Approve #3 (past date)] 409 {"error":"The needed date has passed"}
[4.1 Approve #999] 404 {"error":"Request not found"}
```
---

## 3. Bằng chứng chạy thật – mục 4.2 (Tăng số lượng và lịch sử)

Ghi các ca: thêm 1–20 đơn vị, thêm từ 21 đơn vị, tăng vượt tồn kho, tăng bằng đúng tồn kho, tăng lần thứ 4, số lượng mới sai, yêu cầu đã qua ngày cần, xem lịch sử.

```shell
POST /api/requests/2/increase {"newQuantity":60}
POST /api/requests/5/increase {"newQuantity":150}
POST /api/requests/6/increase {"newQuantity":13}
POST /api/requests/6/increase {"newQuantity":12}
POST /api/requests/7/increase {"newQuantity":70}
POST /api/requests/2/increase {"newQuantity":65}
POST /api/requests/3/increase {"newQuantity":12}
GET  /api/requests/5
```

```text
[4.2 Increase #2 50->60 (+10)] 200 fee=40000 qty=60 modifyCount=1
[4.2 Increase #5 100->150 (+50)] 200 fee=276000 addedAmount=276000
[4.2 Increase #6 over stock (13>12)] 409 {"error":"Not enough stock for the new quantity"}
[4.2 Increase #6 equal stock (12==12)] 200 fee=6900000 qty=12
[4.2 Increase #7 4th time] 409 {"error":"Maximum increase limit (3) reached"}
[4.2 Increase #2 bad packSize] 400 {"error":"newQuantity must be a multiple of the pack size (10)"}
[4.2 Increase #3 past date] 409 {"error":"The needed date has passed"}
[4.2 History #5] 200 historyCount=1 firstAdded=50 fee=276000
```
---

## 4. Bằng chứng chạy thật – mục 4.3 (Xuất kho và báo cáo)

Ghi các ca: phí quản lý làm tròn xuống, phí quản lý tối thiểu, giao tận nơi có phí và được miễn phí, tồn kho giảm sau khi xuất, cách giao sai, xuất yêu cầu chưa duyệt, xuất khi không đủ tồn kho (theo quyết định của bạn), báo cáo một tháng, báo cáo sai tham số.

```shell
npm run build
.\gradlew.bat test --rerun-tasks
```

```text
npm run build: thành công, Vite 5.4.21, 32 modules, built in 438ms.
Gradle: BUILD SUCCESSFUL.
Task43Controller XML: 7 tests, 0 failures, 0 errors, 0 skipped.
Task43Service XML: 14 tests, 0 failures, 0 errors, 0 skipped.
Toàn suite backend được chạy lại ép buộc: 50 tests, 0 failures, 0 errors, 0 skipped.
Live API trên localhost:8080:
- GET /api/health → 200 {"ok":true,"today":"2026-12-18"}.
- GET /api/requests?month=2026-99 → 400 {"error":"month is not a valid month"}.
- POST /api/requests/9999/issue → 404 (Invoke-WebRequest).
- POST /api/requests/8/issue → 409 (Invoke-WebRequest).
- GET /api/reports/monthly?month=2026-99 → 400.
Trước và sau ca live #8, MySQL vẫn là request #8: APPROVED, quantity=40, material #6 stock_quantity=30; do đó ca 409 không làm thay đổi dữ liệu.
MySQL xác nhận database stockroom_db có 8 materials và 22 issue_requests; HikariPool khởi tạo kết nối MySQL thành công.
Chưa ghi nhận kết quả live cho toàn bộ các ca Task 4.1–4.3; phần live mutation tập trung chưa được thực hiện trong phiên xác minh này. Các ca còn lại được ghi nhận qua test backend suite.
```

---

## 5. Phản biện mã agent – mục 4.4 (`sample-agent.diff`)

| STT | Đoạn mã lỗi | Hậu quả khi chạy thật (ví dụ bằng dữ liệu mẫu) | Cách sửa đúng |
|---|---|---|---|
| 1 | `IssueRequestService.listRequests` (diff dòng 232): `.filter(r -> r.getNeededDate().getMonthValue() == targetMonth.getMonthValue())` | Chỉ so sánh tháng (`1..12`), bỏ qua năm. Khi lọc `GET /api/requests?month=2026-12`, kết quả trả về nhầm cả yêu cầu `#20` (`needed_date = 2025-12-10`) và `#21` (`needed_date = 2025-12-19`) của năm 2025. | So sánh cả năm và tháng bằng `YearMonth`: `.filter(r -> YearMonth.from(r.getNeededDate()).equals(targetMonth))`. |
| 2 | `IssueRequestService.increaseQuantity` (diff dòng 285): `IssueRequest request = issueRequestRepository.findById(requestId).get();` | Gọi `.get()` trực tiếp trên `Optional`. Với dữ liệu mẫu chỉ có ID `1..22`, khi gọi `POST /api/requests/999/increase` sẽ ném `NoSuchElementException` và trả về HTTP `500 Internal Server Error` thay vì `404`. | Thay bằng `IssueRequest request = findRequest(requestId);` để ném `ApiException(HttpStatus.NOT_FOUND, "Request not found")` trả HTTP `404`. |
| 3 | `IssueRequestService.increaseQuantity` (diff dòng 306): `if (request.getModifyCount() > MAX_INCREASE_COUNT)` (`MAX_INCREASE_COUNT = 3`) | Sai điều kiện biên (`>` thay vì `>=`). Yêu cầu `#7` (`Giay ve sinh cuon`, `PENDING`, `quantity = 60`, `needed_date = 2026-12-29`) đang có `modify_count = 3`; khi tăng lần thứ 4 lên `70`, `3 > 3` là `false` nên hệ thống vẫn cho phép tăng lên `modify_count = 4` (`added_amount = 300000`) thay vì chặn. | Đổi điều kiện thành `if (request.getModifyCount() >= MAX_INCREASE_COUNT)` để chặn lần tăng thứ 4 với HTTP `409 Conflict`. |

---

## 6. Git, phạm vi sửa và build (mục 4.5)

Dán kết quả `git log --oneline`, `git diff --stat <commit đầu> HEAD`, `git status` và `npm run build` (trong `frontend/`). Ghi 1–2 câu nhận xét: có tệp nào bị sửa ngoài phạm vi không.

```text
$ git log --oneline
a109754 feat: complete stockroom task 4.3
16a2d59 feat: complete stockroom task 4.2
bd810b6 feat: complete stockroom task 4.1
cea3593 docs: finalize StockRoom specification and implementation plan
5948362 first

$ git diff --stat 5948362 HEAD
 starter-kit/AGENTS.md                              | 92 +++
 starter-kit/docs/plans/stockroom.md                | 242 +++++++
 starter-kit/docs/specs/stockroom.md                | 290 +++++++
 .../controller/IssueRequestController.java         | 34 +-
 .../com/stockroom/controller/ReportController.java | 23 +
 .../com/stockroom/dto/IncreaseQuantityRequest.java | 8 +
 .../com/stockroom/dto/IssueDeliveryRequest.java    | 8 +
 .../com/stockroom/model/QuantityIncreaseLog.java   | 51 +++
 .../repository/IssueRequestRepository.java         | 23 +
 .../repository/MaterialRepository.java             | 9 +
 .../repository/QuantityIncreaseLogRepository.java  | 9 +
 .../com/stockroom/service/IssueRequestService.java | 286 +++++-
 .../IssueRequestControllerTask41Test.java          | 120 +++
 .../IssueRequestControllerTask42Test.java          | 154 +++
 .../IssueRequestControllerTask43Test.java          | 167 +++
 .../service/IssueRequestServiceTask41Test.java     | 223 ++++
 .../service/IssueRequestServiceTask42Test.java     | 319 +++
 .../service/IssueRequestServiceTask43Test.java     | 702 +++++
 starter-kit/stockroom-supply/frontend/src/App.jsx  | 296 +++++
 .../frontend/src/api/requestsApi.js               | 42 +-
 .../stockroom-supply/frontend/src/styles.css       | 3 +
 21 files changed, 3094 insertions(+), 7 deletions(-)

$ git status
 M starter-kit/docs/specs/stockroom.md
 M starter-kit/stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java
 M starter-kit/stockroom-supply/backend/src/test/java/com/stockroom/controller/IssueRequestControllerTask43Test.java
 M starter-kit/stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTask43Test.java
 M starter-kit/submission.md

$ npm run build (tại starter-kit/stockroom-supply/frontend/)
> stockroom-frontend@1.0.0 build
> vite build

vite v5.4.21 building for production...
transforming...
✓ 32 modules transformed.
rendering chunks...
computing gzip size...
dist/index.html                   0.42 kB │ gzip:  0.29 kB
dist/assets/index-BmD-qDI-.css    1.14 kB │ gzip:  0.54 kB
dist/assets/index-D0DpSjZC.js   154.49 kB │ gzip: 49.23 kB
✓ built in 438ms

Nhận xét: Các thay đổi working tree hiện tại nằm trong đặc tả/bổ sung Task 4.3 và submission.md; không thấy sample-agent.diff, database/init.sql hoặc .env bị sửa trong trạng thái Git. Các build/artifact không nằm trong status.
```
