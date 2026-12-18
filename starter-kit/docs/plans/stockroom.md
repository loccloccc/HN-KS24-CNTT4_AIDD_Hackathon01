# Kế hoạch triển khai StockRoom (Hackathon 01 – Exam 09)

Kế hoạch này chia công việc tuần tự theo 4 task (`Task 4.1 → Task 4.2 → Task 4.3 → Task 4.4`) dựa trên quy ước tại `AGENTS.md` và đặc tả tại `docs/specs/stockroom.md`.

### Nguyên tắc điều phối bắt buộc
- **Không triển khai nhiều task cùng lúc.** Chỉ thực hiện từng task theo đúng thứ tự `Task 4.1 → Task 4.2 → Task 4.3 → Task 4.4`.
- **Cổng kiểm soát giữa các task:** Task sau chỉ được bắt đầu khi task trước đã hoàn tất viết test, chạy kiểm tra thực tế đạt yêu cầu và được xác nhận hoàn thành.
- **Lệnh kiểm tra chuẩn trên môi trường Windows PowerShell hiện tại (từ repo root):**
  - Test backend: `Set-Location stockroom-supply/backend; .\gradlew.bat test`
  - Build frontend: `Set-Location stockroom-supply/frontend; npm run build`
  - *(macOS/Linux dùng `./gradlew test` tại `stockroom-supply/backend/`).*
- **Lưu ý trước khi code Task 4.3:** Đối chiếu lại các mục chưa xác minh từ đề gốc tại `docs/specs/stockroom.md` (Mục 8.2–8.3 về tên route/field JSON báo cáo và quy tắc xuất kho nếu `neededDate < TODAY`). Ngưỡng miễn phí giao hàng `DOOR` đã được chốt là **`1,500,000` VND**.

---

## Task 4.1 — Tạo yêu cầu theo quy cách, lọc theo tháng và duyệt yêu cầu

### 1. Mục tiêu
- Bổ sung kiểm tra bội số `packSize` khi tạo yêu cầu xuất kho.
- Hỗ trợ lọc danh sách yêu cầu theo `month=YYYY-MM` (khớp cả năm và tháng của `neededDate`) kết hợp `status`.
- Bổ sung nghiệp vụ duyệt yêu cầu (`PENDING` → `APPROVED`), chặn các trạng thái khác hoặc yêu cầu đã qua ngày cần (`neededDate < TODAY`) bằng `409 Conflict`.
- Cập nhật UI lọc tháng và nút duyệt yêu cầu trên frontend.

### 2. Các file dự kiến thay đổi
- **Backend:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/IssueRequestController.java`
- **Frontend:**
  - `stockroom-supply/frontend/src/api/requestsApi.js`
  - `stockroom-supply/frontend/src/App.jsx`
  - `stockroom-supply/frontend/src/styles.css` *(chỉ bổ sung nhẹ nếu cần căn chỉnh bộ lọc/nút)*
- **Test:**
  - `stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTask41Test.java`

### 3. Trình tự triển khai
1. Đọc lại `docs/specs/stockroom.md` (Mục 2.1 và Mục 6 phần `TC-41-*`).
2. Cập nhật `IssueRequestService.java`:
   - Kiểm tra `quantity % material.getPackSize() != 0` trong `createRequest`.
   - Thêm `parseStrictMonth(String rawMonth, String fieldName)`.
   - Mở rộng `listRequests(String statusFilter, String monthFilter)` lọc `YearMonth.from(r.getNeededDate()).equals(targetMonth)` kết hợp `status`.
   - Thêm `findRequest(Long id)` và `approveRequest(Long id)`.
3. Cập nhật `IssueRequestController.java`: thêm `@RequestParam(required = false) String month` vào `GET /api/requests` và thêm `POST /api/requests/{id}/approve`.
4. Viết và chạy `IssueRequestServiceTask41Test.java` bằng `.\gradlew.bat test`.
5. Cập nhật `requestsApi.js` (`fetchRequests`, `approveRequest`) và `App.jsx` (ô lọc `month` + nút **Duyệt** cho dòng `PENDING`).
6. Chạy `npm run build` và kiểm tra thực tế trên UI/API (lưu lại đầu vào/kết quả phục vụ mục 2 của `submission.md`).

### 4. Validation và xử lý lỗi
- `POST /api/requests`: `quantity % packSize != 0` → `400 Bad Request` (`ApiException`).
- `GET /api/requests`: `month` khác rỗng nhưng sai regex `^\d{4}-\d{2}$` hoặc không hợp lệ lịch (VD `2026-13`, `2026-1`) → `400 Bad Request`.
- `POST /api/requests/{id}/approve`:
  - Không tìm thấy `id` → `404 Not Found`.
  - `status != PENDING` (`APPROVED`, `ISSUED`, `REJECTED`) → `409 Conflict`.
  - `neededDate.isBefore(getToday())` → `409 Conflict`.

### 5. Test cần viết/chạy
- Chạy unit/integration test backend (`TC-41-01` đến `TC-41-09`):
  - Tạo yêu cầu hợp lệ (`materialId=1`, `packSize=5`, `quantity=15`) → `201`.
  - Tạo sai quy cách (`quantity=7`) → `400`.
  - Lọc `month=2026-12` → chỉ trả về bản ghi `2026-12`, không lẫn `#20`, `#21` (`2025-12`).
  - Lọc kết hợp `status=PENDING&month=2026-12`, và ca `month` sai định dạng → `400`.
  - Duyệt `#1` (`PENDING`, `needed_date = TODAY`) → `200`, `APPROVED`, tồn kho giữ nguyên.
  - Duyệt `#3` (`needed_date = 2026-12-17 < TODAY`) → `409`.
  - Duyệt `#4` (`APPROVED`), `#11` (`REJECTED`), `#13` (`ISSUED`) → `409`; duyệt `9999` → `404`.
- Lệnh chạy kiểm tra:
  - `Set-Location stockroom-supply/backend; .\gradlew.bat test`
  - `Set-Location stockroom-supply/frontend; npm run build`

### 6. Điều kiện xác nhận hoàn thành
- Toàn bộ test Task 4.1 và các test hiện có đều chạy thực tế và pass 100%.
- `npm run build` tại `stockroom-supply/frontend/` thành công không lỗi.
- Lọc `status + month` và duyệt trên UI/API hoạt động đúng, không sửa `stockroom-supply/database/init.sql` hay `sample-agent.diff`.
- Chỉ sau khi xác nhận xong mới chuyển sang **Task 4.2**.

---

## Task 4.2 — Tăng số lượng theo bậc giá và lịch sử thay đổi

### 1. Mục tiêu
- Triển khai API xem chi tiết kèm lịch sử tăng số lượng (`GET /api/requests/{id}`).
- Triển khai nghiệp vụ tăng số lượng (`POST /api/requests/{id}/increase`) cho yêu cầu `PENDING`/`APPROVED` với giới hạn tối đa 3 lần, mỗi lần tối đa +60 đơn vị, bội số `packSize`, kiểm tra tồn kho và ngày cần, tính phí theo 3 bậc (100% / 90% / 80%) và lưu log vào `quantity_increase_logs` trong cùng `@Transactional`.
- Cập nhật UI cho phép tăng số lượng và xem lịch sử thay đổi.

### 2. Các file dự kiến thay đổi
- **Database / Model / Repository / DTO:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/model/QuantityIncreaseLog.java` *(tạo mới, ánh xạ `quantity_increase_logs`)*
  - `stockroom-supply/backend/src/main/java/com/stockroom/repository/QuantityIncreaseLogRepository.java` *(tạo mới)*
  - `stockroom-supply/backend/src/main/java/com/stockroom/dto/IncreaseQuantityRequest.java` *(tạo mới)*
- **Backend Service / Controller:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/IssueRequestController.java`
- **Frontend:**
  - `stockroom-supply/frontend/src/api/requestsApi.js`
  - `stockroom-supply/frontend/src/App.jsx`
  - `stockroom-supply/frontend/src/styles.css` *(nếu cần style phần chi tiết/lịch sử)*
- **Test:**
  - `stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTask42Test.java`

### 3. Trình tự triển khai
1. Đọc lại `docs/specs/stockroom.md` (Mục 2.2, Mục 3, Mục 4.1 và Mục 6 phần `TC-42-*`).
2. Tạo `IncreaseQuantityRequest.java`, `QuantityIncreaseLog.java`, `QuantityIncreaseLogRepository.java` (`findByRequestIdOrderByIdAsc`).
3. Cập nhật `IssueRequestService.java`:
   - Thêm `calculateIncreaseFee(int unitPrice, int addedUnits)`.
   - Thêm `getRequestDetail(Long id)`.
   - Thêm `@Transactional` `increaseQuantity(Long id, Integer newQuantity)`.
4. Cập nhật `IssueRequestController.java`: thêm `GET /api/requests/{id}` và `POST /api/requests/{id}/increase`.
5. Viết và chạy `IssueRequestServiceTask42Test.java` bằng `.\gradlew.bat test`.
6. Cập nhật `requestsApi.js` (`fetchRequestDetail`, `increaseRequestQuantity`) và `App.jsx` (thao tác tăng số lượng + xem chi tiết/lịch sử).
7. Chạy `npm run build` và kiểm tra thực tế trên UI/API (lưu lại bằng chứng phục vụ mục 3 của `submission.md`).

### 4. Validation và xử lý lỗi
- `GET /api/requests/{id}`: không tìm thấy → `404 Not Found`.
- `POST /api/requests/{id}/increase`:
  - `newQuantity == null`, `newQuantity <= oldQuantity`, `addedUnits > 60`, hoặc `newQuantity % packSize != 0` → `400 Bad Request`.
  - Không tìm thấy `id` (dùng `findRequest(id)`, không gọi `.get()` trực tiếp) → `404 Not Found`.
  - `status` không phải `PENDING` hoặc `APPROVED` (`ISSUED`, `REJECTED`) → `409 Conflict`.
  - `neededDate.isBefore(getToday())` → `409 Conflict`.
  - `modifyCount >= 3` (chú ý dùng `>=`, không dùng `>`) → `409 Conflict`.
  - `newQuantity > material.getStockQuantity()` → `409 Conflict`.
  - Lỗi trong quá trình lưu log → rollback toàn bộ `@Transactional`.

### 5. Test cần viết/chạy
- Chạy unit/integration test backend (`TC-42-01` đến `TC-42-10`):
  - Tăng `1..20` đơn vị (`#1` từ `20` lên `30`) → phí `720,000` (100%).
  - Tăng `>= 21` đơn vị (`#5` từ `100` lên `150`, +50) → phí `276,000`.
  - Tăng `+61` / `+70` đơn vị, `<= oldQuantity`, sai `packSize`, thiếu `newQuantity` → `400`.
  - Tăng bằng đúng tồn kho (`#6` từ `6` lên `12 == stock 12`) → `200`; vượt tồn kho (`6` lên `13`) → `409`.
  - Tăng lần thứ 4 trên `#7` (`modify_count = 3`) → `409`.
  - Tăng trên `#3` (quá ngày cần), `#11` (`REJECTED`), `#13` (`ISSUED`) → `409`; trên `9999` → `404`.
  - Kiểm tra `GET /api/requests/{id}` trả đúng danh sách `history` và rollback transaction khi ghi log lỗi.
- Lệnh chạy kiểm tra:
  - `Set-Location stockroom-supply/backend; .\gradlew.bat test`
  - `Set-Location stockroom-supply/frontend; npm run build`

### 6. Điều kiện xác nhận hoàn thành
- Toàn bộ test Task 4.1 + 4.2 chạy thực tế và pass 100%.
- Bảng `quantity_increase_logs` khởi tạo sạch qua JPA, không phá vỡ `stockroom-supply/database/init.sql`.
- `npm run build` pass, UI thao tác tăng số lượng và xem lịch sử hoạt động đúng.
- Chỉ sau khi xác nhận xong mới chuyển sang **Task 4.3**.

---

## Task 4.3 — Xuất kho, tính phí, transaction và báo cáo tháng

### 1. Mục tiêu
- Triển khai nghiệp vụ xuất kho (`APPROVED` → `ISSUED`) trong `@Transactional`: chỉ `ISSUED` mới trừ tồn kho, xử lý trường hợp thiếu tồn kho bằng `409 Conflict` (không trừ kho một phần, giữ nguyên `APPROVED`).
- Tính chính xác `handlingFee` (2%, làm tròn xuống bội số `1,000`, tối thiểu `10,000`), `deliveryFee` (`PICKUP = 0`; `DOOR = 30,000` nếu giá trị tạm tính `< 1,500,000`, `0` nếu `>= 1,500,000`) và `totalAmount`.
- Triển khai báo cáo tháng theo `issued_date` hiển thị đủ 3 nhóm `OFFICE`, `CLEANING`, `IT`.
- Cập nhật UI xuất kho, hiển thị các khoản phí và màn hình báo cáo tháng.

### 2. Các file dự kiến thay đổi
- **Backend DTO / Repository / Service / Controller:**
  - `stockroom-supply/backend/src/main/java/com/stockroom/dto/IssueDeliveryRequest.java` *(tạo mới)*
  - `stockroom-supply/backend/src/main/java/com/stockroom/repository/MaterialRepository.java` *(nếu bổ sung khóa bi quan `PESSIMISTIC_WRITE`)*
  - `stockroom-supply/backend/src/main/java/com/stockroom/repository/IssueRequestRepository.java` *(nếu bổ sung query báo cáo)*
  - `stockroom-supply/backend/src/main/java/com/stockroom/service/IssueRequestService.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/IssueRequestController.java`
  - `stockroom-supply/backend/src/main/java/com/stockroom/controller/ReportController.java` *(tạo mới cho `/api/reports/...`)*
- **Frontend:**
  - `stockroom-supply/frontend/src/api/requestsApi.js`
  - `stockroom-supply/frontend/src/App.jsx`
  - `stockroom-supply/frontend/src/styles.css`
- **Test:**
  - `stockroom-supply/backend/src/test/java/com/stockroom/service/IssueRequestServiceTask43Test.java`

### 3. Trình tự triển khai
1. Đọc lại `docs/specs/stockroom.md` (Mục 2.3, Mục 3, Mục 4.2–4.3, Mục 6 phần `TC-43-*`, Mục 8.1–8.3) và đối chiếu các mục chưa xác minh (route/field JSON báo cáo, hành vi `neededDate < TODAY` khi xuất) với đề gốc nếu có.
2. Tạo `IssueDeliveryRequest.java` (`String deliveryType`).
3. Cập nhật `IssueRequestService.java`:
   - Thêm `calculateHandlingFee(int goodsAmount)` (2% làm tròn xuống 1,000, tối thiểu `10,000`).
   - Thêm `calculateDeliveryFee(DeliveryType deliveryType, int goodsAmount)` (`PICKUP` → `0`; `DOOR` với `goodsAmount >= 1,500,000` → `0`, ngược lại `30,000`).
   - Thêm `@Transactional` `issueRequest(Long id, String rawDeliveryType)`: trừ `material.stockQuantity`, cập nhật `deliveryType`, `handlingFee`, `deliveryFee`, `totalAmount`, `status = ISSUED`, `issuedDate = getToday()`.
   - Thêm `getMonthlyReport(String rawMonth)`: lọc `ISSUED` theo `issuedDate`, khởi tạo đủ 3 nhóm `OFFICE`, `CLEANING`, `IT`.
4. Thêm endpoint xuất kho vào `IssueRequestController.java` và tạo `ReportController.java`.
5. Viết và chạy `IssueRequestServiceTask43Test.java` bằng `.\gradlew.bat test`.
6. Cập nhật `requestsApi.js` (`issueRequest`, `fetchMonthlyReport`) và `App.jsx` (nút xuất kho + chọn `PICKUP`/`DOOR`, hiển thị cột phí/tổng tiền, card báo cáo tháng).
7. Chạy `npm run build` và kiểm tra thực tế trên UI/API (lưu lại bằng chứng phục vụ mục 4 của `submission.md`).

### 4. Validation và xử lý lỗi
- Xuất kho (`POST /api/requests/{id}/issue`):
  - `deliveryType` null, rỗng hoặc không thuộc `PICKUP`/`DOOR` → `400 Bad Request`.
  - Không tìm thấy `id` → `404 Not Found`.
  - `status != APPROVED` (`PENDING`, `ISSUED`, `REJECTED`) → `409 Conflict`, không trừ kho.
  - `request.quantity > material.stockQuantity` (ca `#8`: `40 > 30`) → `409 Conflict`, không trừ kho một phần và giữ nguyên `APPROVED` (Mục 8.1).
- Báo cáo tháng (`GET /api/reports/monthly?month=YYYY-MM`):
  - Thiếu `month` hoặc sai định dạng/tháng không hợp lệ qua `parseStrictMonth` → `400 Bad Request`.

### 5. Test cần viết/chạy
- Chạy unit/integration test backend (`TC-43-01` đến `TC-43-09`, gồm cả `TC-43-03a` và `TC-43-03b`):
  - `TC-43-01`: `#9` (`goodsAmount=2,160,000`, `PICKUP`) → `handlingFee=43,000` (làm tròn xuống), `deliveryFee=0`, `totalAmount=2,203,000`, tồn kho vật tư `#1` giảm `150 → 120`.
  - `TC-43-02`: duyệt `#2` rồi xuất `PICKUP` (`goodsAmount=200,000`) → `handlingFee=10,000` (tối thiểu), `totalAmount=210,000`, tồn kho vật tư `#2` giảm `300 → 250`.
  - `TC-43-03`: `#5` (`DOOR`, `600,000 < 1,500,000`) → `deliveryFee=30,000`, `totalAmount=642,000`; `#4` (`DOOR`, `2,500,000 >= 1,500,000`) → `deliveryFee=0`, `totalAmount=2,550,000`.
  - `TC-43-03a`: biên sát ngưỡng dưới **`1,499,999` VND** (fixture/mock unit test) với `DOOR` → `handlingFee=29,000`, `deliveryFee=30,000`, `totalAmount=1,558,999`.
  - `TC-43-03b`: biên đúng ngưỡng **`1,500,000` VND** (vật tư `#7`, `qty=6`, `unitPrice=250,000`) với `DOOR` → `handlingFee=30,000`, `deliveryFee=0`, `totalAmount=1,530,000`.
  - `TC-43-04`..`TC-43-07`: `deliveryType` sai (`400`), chưa `APPROVED` (`409`), thiếu tồn kho `#8` (`409`, kho giữ `30`, giữ `APPROVED`), không tồn tại (`404`).
  - `TC-43-08`, `TC-43-09`: báo cáo `2026-11` (chỉ có `#19` nhóm `OFFICE`, vẫn đủ `OFFICE`, `CLEANING`, `IT`), báo cáo `2026-12` theo `issued_date`, tham số `month` sai (`400`).
- Lệnh chạy kiểm tra:
  - `Set-Location stockroom-supply/backend; .\gradlew.bat test`
  - `Set-Location stockroom-supply/frontend; npm run build`

### 6. Điều kiện xác nhận hoàn thành
- Toàn bộ test Task 4.1 + 4.2 + 4.3 chạy thực tế và pass 100%.
- Giao dịch xuất kho đảm bảo nguyên tử, không trừ kho một phần khi lỗi hoặc thiếu tồn kho.
- `npm run build` pass, giao diện xuất kho và báo cáo tháng hoạt động đúng.
- Chỉ sau khi xác nhận xong mới chuyển sang **Task 4.4**.

---

## Task 4.4 — Phân tích 3 lỗi trong `sample-agent.diff` và cập nhật `submission.md`

### 1. Mục tiêu
- Phân tích chính xác 3 lỗi trong `sample-agent.diff` bằng dẫn chứng dữ liệu mẫu từ `stockroom-supply/database/init.sql` và đề xuất cách sửa đúng.
- Hoàn thiện bảng phản biện mục 5 và tổng hợp đầy đủ bằng chứng chạy thật vào `submission.md` mà không làm thay đổi `sample-agent.diff`.

### 2. Các file dự kiến thay đổi
- **Chỉ chỉnh sửa:** `submission.md` (mục 5 và hoàn thiện các mục 1, 2, 3, 4, 6).
- **Tuyệt đối không sửa:** `sample-agent.diff`, mã nguồn `stockroom-supply/backend/`, `stockroom-supply/frontend/`, `stockroom-supply/database/init.sql`.

### 3. Trình tự triển khai
1. Đọc lại `sample-agent.diff` và đối chiếu 3 lỗi với `stockroom-supply/database/init.sql` và `docs/specs/stockroom.md` (Mục 2.4).
2. Điền đầy đủ 3 dòng trong bảng mục 5 của `submission.md` (Đoạn mã lỗi, Hậu quả khi chạy thật bằng dữ liệu mẫu, Cách sửa đúng).
3. Hoàn thiện các mục 1, 2, 3, 4, 6 trong `submission.md` bằng kết quả chạy thật (không bịa số liệu).
4. Kiểm tra `git diff sample-agent.diff` rỗng và chạy bộ kiểm tra cuối cùng.

### 4. Validation và xử lý lỗi
- Xác minh 3 lỗi không bị thiếu hoặc sai số dòng/tên hàm:
  1. `IssueRequestService.listRequests` (dòng 232 diff): chỉ so sánh `getMonthValue()` bỏ qua năm (`#20`, `#21` năm `2025` lọt vào kết quả `2026-12`) → sửa bằng `YearMonth.from(r.getNeededDate()).equals(targetMonth)`.
  2. `IssueRequestService.increaseQuantity` (dòng 285 diff): gọi `.findById(requestId).get()` gây `500` với ID không tồn tại (`999`) → sửa bằng `findRequest(requestId)` trả `404`.
  3. `IssueRequestService.increaseQuantity` (dòng 306 diff): dùng `modifyCount > MAX_INCREASE_COUNT` (`> 3`) làm yêu cầu `#7` (`modify_count = 3`) vẫn tăng được lần 4 → sửa thành `>= MAX_INCREASE_COUNT`.
- Xác minh code thật của dự án đã tránh được cả 3 lỗi này qua các test `TC-41-03`, `TC-42-07`, `TC-42-09`.

### 5. Test cần viết/chạy
- Chạy lại toàn bộ test suite backend và build frontend sau mọi thay đổi cuối cùng:
  - `Set-Location stockroom-supply/backend; .\gradlew.bat test`
  - `Set-Location stockroom-supply/frontend; npm run build`
- Kiểm tra phạm vi Git:
  - `git diff sample-agent.diff` *(kết quả phải rỗng)*
  - `git status --short`

### 6. Điều kiện xác nhận hoàn thành
- Bảng mục 5 trong `submission.md` đầy đủ 3 lỗi, đúng dòng code trong `sample-agent.diff`, có ví dụ bằng dữ liệu mẫu `init.sql` và cách sửa đúng.
- `sample-agent.diff` nguyên vẹn 100%.
- `.\gradlew.bat test` và `npm run build` pass sau lần sửa cuối cùng, `git status` không có tệp bị cấm (`.env`, `build/`, `node_modules/`, `dist/`).
