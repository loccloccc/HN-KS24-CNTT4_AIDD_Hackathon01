# Đặc tả hệ thống StockRoom (Hackathon 01 – Exam 09)

> **Lưu ý nguồn tài liệu:** Đặc tả này được tổng hợp trực tiếp từ mã nguồn starter-kit (`stockroom-supply/`), dữ liệu mẫu (`stockroom-supply/database/init.sql`), file đối chiếu (`sample-agent.diff`), phiếu nộp bài (`submission.md`) và các quy định trong yêu cầu chuẩn bị tài liệu. Do không có tệp văn bản đề bài gốc của Exam 09 trong workspace, các chi tiết chưa thể xác minh chắc chắn từ dữ liệu hiện có được tách riêng tại **Mục 8 (Các vấn đề chưa được quy định rõ & Quyết định đề xuất)** để xác nhận trước khi triển khai.

---

## 1. Chức năng đã có trong starter-kit

### 1.1. Backend (`stockroom-supply/backend`)
- `GET /api/health` (`HealthController`): Trả về `{"ok": true, "today": "YYYY-MM-DD"}` lấy từ `STOCKROOM_TODAY` (mặc định `2026-12-18`).
- `GET /api/materials` (`MaterialController`): Trả về `{"materials": [...]}` sắp xếp theo `id` tăng dần. Gồm 8 vật tư thuộc 3 nhóm `OFFICE`, `CLEANING`, `IT`.
- `GET /api/requests?status=...` (`IssueRequestController`):
  - Trả về `{"requests": [...]}` sắp xếp theo `id` tăng dần.
  - Hỗ trợ lọc tùy chọn theo `status` (`PENDING`, `APPROVED`, `ISSUED`, `REJECTED`). Giá trị không hợp lệ trả `400 {"error": "Invalid status filter"}`.
- `POST /api/requests` (`IssueRequestController`):
  - Tạo yêu cầu xuất kho mới với `status = PENDING`.
  - Đã kiểm tra: `departmentName` không rỗng (`400`), `materialId` không null (`400`), `material` tồn tại (`404`), `neededDate` đúng định dạng `YYYY-MM-DD` và hợp lệ lịch (`400`), `neededDate >= today` (`400`), `quantity >= 1` (`400`), `quantity <= material.stockQuantity` (`409`).
  - Chưa kiểm tra bội số `packSize`.
  - Gán `unitPrice = material.unitPrice`, `baseAmount = quantity * unitPrice`, trả `201 {"request": ...}`.
- Xử lý lỗi chung (`GlobalExceptionHandler`): Bắt `ApiException` trả HTTP status tương ứng với body `{"error": "<message>"}`; bắt lỗi JSON sai cú pháp trả `400 {"error": "Invalid JSON payload"}`.

### 1.2. Frontend (`stockroom-supply/frontend`)
- Hiển thị ngày hệ thống `today` và banner thông báo thành công/lỗi.
- Bảng **Vật tư trong kho**: ID, Vật tư, Loại (`OFFICE`/`CLEANING`/`IT`), Quy cách (`packSize unit`), Đơn giá, Tồn kho.
- Form **Tạo yêu cầu xuất kho**: chọn vật tư, nhập phòng ban, ngày cần, số lượng.
- Bộ lọc theo `status` và bảng **Danh sách yêu cầu**: ID, Vật tư, Phòng ban, Ngày cần, Số lượng, Tiền hàng (`baseAmount + addedAmount`), Trạng thái.

### 1.3. Database mẫu (`stockroom-supply/database/init.sql`)
- Bảng `materials` (8 bản ghi, ID `1..8`).
- Bảng `issue_requests` (22 bản ghi, ID `1..22`), gồm đủ các trạng thái `PENDING`, `APPROVED`, `ISSUED`, `REJECTED`, các ca có `modify_count = 1..3`, ca quá hạn (`#3`: `2026-12-17`), ca vượt tồn kho dù đã `APPROVED` (`#8`: `quantity = 40`, `stock_quantity = 30`), ca ở tháng `2026-11` (`#19`) và `2025-12` (`#20`, `#21`).

---

## 2. Yêu cầu chức năng theo từng Task

### 2.1. Task 4.1 — Tạo yêu cầu theo quy cách, lọc theo tháng và duyệt yêu cầu
1. **Ràng buộc quy cách khi tạo yêu cầu (`POST /api/requests`):**
   - `quantity` phải là bội số nguyên dương của `material.packSize` (`quantity % material.packSize == 0`).
   - Nếu vi phạm, trả `400 Bad Request` với thông báo rõ ràng (ví dụ: `"quantity must be a multiple of the pack size (<packSize>)"`).
2. **Lọc danh sách theo tháng kết hợp trạng thái (`GET /api/requests`):**
   - Hỗ trợ query param `month=YYYY-MM` (tùy chọn) kết hợp cùng `status` (tùy chọn).
   - Nếu `month` được truyền (khác rỗng) nhưng sai định dạng `^\d{4}-\d{2}$` hoặc không parse được thành `YearMonth` hợp lệ (ví dụ `2026-13`, `2026-1`, `abc`), trả `400 Bad Request`.
   - Lọc theo **`neededDate`** khớp cả **năm và tháng** (`YearMonth.from(request.getNeededDate()).equals(targetMonth)`). Ví dụ `month=2026-12` chỉ trả về các yêu cầu có `needed_date` trong tháng 12/2026, không lẫn `2025-12` (`#20`, `#21`).
   - Khi truyền đồng thời `status` và `month`, áp dụng điều kiện **AND**.
3. **Duyệt yêu cầu (`POST /api/requests/{id}/approve`):**
   - Tìm yêu cầu theo `id`; không tồn tại trả `404 Not Found`.
   - Chỉ yêu cầu có trạng thái `PENDING` mới được duyệt; nếu đang ở `APPROVED`, `ISSUED`, hoặc `REJECTED`, trả `409 Conflict`.
   - Nếu `neededDate < today` (`neededDate.isBefore(today)`), không được duyệt và trả `409 Conflict` (ví dụ ca `#3` có `needed_date = 2026-12-17 < 2026-12-18`).
   - Lưu ý: Duyệt yêu cầu **không** trừ tồn kho (`stock_quantity`).
   - Chuyển `status = APPROVED` và trả `200 OK` với `{"request": ...}`.
4. **Frontend (Task 4.1):**
   - Bổ sung bộ lọc tháng (`YYYY-MM`) kết hợp bộ lọc `status` hiện có.
   - Bổ sung nút thao tác **Duyệt** cho các dòng có trạng thái `PENDING` và cập nhật lại danh sách/banner sau khi duyệt.

---

### 2.2. Task 4.2 — Tăng số lượng theo bậc giá và lịch sử thay đổi
1. **Xem chi tiết và lịch sử tăng số lượng (`GET /api/requests/{id}`):**
   - Không tìm thấy yêu cầu trả `404 Not Found`.
   - Trả `200 OK` với `{"request": <IssueRequest>, "history": [<QuantityIncreaseLog>, ...]}` sắp xếp theo thứ tự tăng dần (`id` asc).
2. **Tăng số lượng (`POST /api/requests/{id}/increase`):**
   - Đầu vào JSON: `{"newQuantity": <Integer>}`.
   - Kiểm tra `newQuantity` không null (`400 Bad Request`).
   - Tìm yêu cầu theo `id`; không tồn tại trả `404 Not Found`.
   - **Trạng thái hợp lệ:** Chỉ áp dụng cho yêu cầu đang ở `PENDING` hoặc `APPROVED`. Nếu là `ISSUED` hoặc `REJECTED`, trả `409 Conflict`.
   - **Số lượng mới hợp lệ:**
     - `newQuantity > currentQuantity` (nếu `<=` trả `400 Bad Request`).
     - Số đơn vị tăng thêm `addedUnits = newQuantity - currentQuantity` phải `<= 60` (mỗi lần tăng không quá 60 đơn vị; nếu `> 60` trả `400 Bad Request`).
     - `newQuantity` phải chia hết cho `material.packSize` (`newQuantity % packSize == 0`; nếu sai trả `400 Bad Request`).
   - **Ngày cần:** Nếu `neededDate < today`, trả `409 Conflict`.
   - **Giới hạn số lần tăng:** Tối đa `3` lần (`modifyCount < 3`). Nếu `modifyCount >= 3` (ví dụ ca `#7` đã có `modify_count = 3`), lần tăng thứ 4 phải bị chặn và trả `409 Conflict`.
   - **Tồn kho:** Nếu `newQuantity > material.stockQuantity`, trả `409 Conflict` (nếu `newQuantity == material.stockQuantity` vẫn cho phép).
   - **Tính phí tăng thêm theo tier** (xem Mục 4.1) trên `addedUnits` với `request.unitPrice`.
   - **Cập nhật & ghi lịch sử (trong cùng `@Transactional`):**
     - `request.quantity = newQuantity`
     - `request.modifyCount = request.modifyCount + 1`
     - `request.addedAmount = request.addedAmount + fee`
     - Không thay đổi `baseAmount` và không trừ `material.stockQuantity`.
     - Thêm bản ghi vào bảng lịch sử `quantity_increase_logs` (`request_id`, `old_quantity`, `new_quantity`, `added_quantity`, `fee`, `created_at = today`).
   - Trả `200 OK` với `{"request": ..., "fee": ..., "history": [...]}`.
3. **Frontend (Task 4.2):**
   - Bổ sung thao tác **Tăng số lượng** trên các yêu cầu `PENDING`/`APPROVED` (nhập `newQuantity`, hiển thị thông báo kết quả/phí tăng thêm hoặc lỗi).
   - Bổ sung phần xem **Chi tiết / Lịch sử tăng số lượng** cho từng yêu cầu.

---

### 2.3. Task 4.3 — Xuất kho, tính phí và báo cáo tháng
1. **Xuất kho (`POST /api/requests/{id}/issue` — xem lưu ý về URL chưa xác minh tại Mục 8.2):**
   - Đầu vào JSON: `{"deliveryType": "PICKUP" | "DOOR"}` (tùy chọn).
   - Kiểm tra `deliveryType`: Mặc định `PICKUP` nếu không truyền (`null` hoặc rỗng/chỉ khoảng trắng); nếu có truyền thì chỉ nhận `PICKUP` hoặc `DOOR` (khác giá trị hợp lệ trả `400 Bad Request`).
   - Tìm yêu cầu theo `id`; không tồn tại trả `404 Not Found`.
   - **Trạng thái hợp lệ:** Chỉ yêu cầu đang ở `APPROVED` mới được xuất kho. Nếu là `PENDING`, `ISSUED`, hoặc `REJECTED`, trả `409 Conflict`.
   - **Kiểm tra tồn kho:** Nếu `request.quantity > material.stockQuantity` (ví dụ ca `#8`: `quantity = 40 > stock_quantity = 30`), trả `409 Conflict`, **không trừ kho một phần và giữ nguyên trạng thái `APPROVED`** (xem Mục 8.1).
   - **Tính tiền & Cập nhật trong cùng `@Transactional`:**
     - Chỉ khi chuyển sang `ISSUED` mới trừ tồn kho: `material.stockQuantity = material.stockQuantity - request.quantity`.
     - Tính `handlingFee`, `deliveryFee`, `totalAmount` theo quy tắc ở Mục 4.2 và 4.3.
     - Cập nhật `request.deliveryType`, `request.handlingFee`, `request.deliveryFee`, `request.totalAmount`, `request.status = ISSUED`, `request.issuedDate = today`.
   - Trả `200 OK` với `{"request": ...}` (hoặc kèm `material` nếu cần, giữ key `"request"` nhất quán).
2. **Báo cáo tháng theo `issued_date` (`GET /api/reports/monthly?month=YYYY-MM` — xem lưu ý về URL và schema chưa xác minh tại Mục 8.2):**
   - Tham số `month` bắt buộc, đúng định dạng `YYYY-MM` (thiếu hoặc sai định dạng trả `400 Bad Request`).
   - Chỉ thống kê các yêu cầu có `status = ISSUED` và `issuedDate` thuộc tháng `month` (`YearMonth.from(issuedDate).equals(targetMonth)`). Không thống kê theo `neededDate`.
   - Kết quả **luôn phải hiển thị đủ cả 3 nhóm vật tư**: `OFFICE`, `CLEANING`, `IT` theo thứ tự cố định, kể cả khi một nhóm có `0` phiếu xuất trong tháng đó (ví dụ `month=2026-11` chỉ có phiếu `#19` nhóm `OFFICE`, thì `CLEANING` và `IT` vẫn phải xuất hiện với giá trị `0`).
3. **Frontend (Task 4.3):**
   - Bổ sung thao tác **Xuất kho** cho yêu cầu ở trạng thái `APPROVED` với lựa chọn `PICKUP` (Tự lấy) / `DOOR` (Giao tận nơi).
   - Hiển thị thông tin phí (`handlingFee`, `deliveryFee`, `totalAmount`, `deliveryType`, `issuedDate`) trên bảng/chi tiết yêu cầu.
   - Cập nhật lại tồn kho vật tư sau khi xuất kho thành công.
   - Bổ sung khu vực **Báo cáo tháng** nhập/chọn `month=YYYY-MM`, hiển thị đủ 3 dòng `OFFICE`, `CLEANING`, `IT`.

---

### 2.4. Task 4.4 — Phản biện mã nguồn `sample-agent.diff` và cập nhật `submission.md`
- Đọc và phân tích 3 lỗi logic/kỹ thuật có sẵn trong `sample-agent.diff` (không sửa file `sample-agent.diff`).
- Điền đầy đủ bảng phản biện tại mục 5 của `submission.md` (đoạn mã lỗi, hậu quả khi chạy thật bằng dữ liệu mẫu trong `stockroom-supply/database/init.sql`, và cách sửa đúng):
  1. **Lỗi 1 — Lọc `month` chỉ so sánh tháng mà bỏ qua năm (`IssueRequestService.listRequests`, dòng 232 diff):**
     - Code lỗi: `r.getNeededDate().getMonthValue() == targetMonth.getMonthValue()`.
     - Hậu quả trên dữ liệu mẫu: Khi lọc `month=2026-12`, hệ thống trả về nhầm cả yêu cầu `#20` (`needed_date = 2025-12-10`) và `#21` (`needed_date = 2025-12-19`) của năm 2025.
     - Cách sửa đúng: So sánh cả năm và tháng: `YearMonth.from(r.getNeededDate()).equals(targetMonth)`.
  2. **Lỗi 2 — Gọi `.get()` trực tiếp trên `Optional` trong `increaseQuantity` (`IssueRequestService.increaseQuantity`, dòng 285 diff):**
     - Code lỗi: `IssueRequest request = issueRequestRepository.findById(requestId).get();`.
     - Hậu quả trên dữ liệu mẫu: Khi gọi `POST /api/requests/999/increase` với ID không tồn tại, ứng dụng ném `NoSuchElementException` (chưa được `GlobalExceptionHandler` xử lý), trả về `500 Internal Server Error` thay vì `404 Not Found` kèm `{"error": "Request not found"}`.
     - Cách sửa đúng: Dùng `IssueRequest request = findRequest(requestId);` để ném `ApiException(HttpStatus.NOT_FOUND, "Request not found")`.
  3. **Lỗi 3 — Điều kiện giới hạn số lần tăng bị lệch biên `>` thay vì `>=` (`IssueRequestService.increaseQuantity`, dòng 306 diff):**
     - Code lỗi: `if (request.getModifyCount() > MAX_INCREASE_COUNT)` (với `MAX_INCREASE_COUNT = 3`).
     - Hậu quả trên dữ liệu mẫu: Yêu cầu `#7` (`Giay ve sinh cuon`, `quantity = 60`, `PENDING`, `needed_date = 2026-12-29`) đang có sẵn `modify_count = 3`. Khi tăng lần thứ 4 (ví dụ lên `70`), điều kiện `3 > 3` là `false` nên hệ thống vẫn cho phép tăng lên `modify_count = 4` thay vì chặn với `409 Conflict`.
     - Cách sửa đúng: Đổi thành `if (request.getModifyCount() >= MAX_INCREASE_COUNT)`.

---

## 3. Quy tắc Transaction và Cập nhật Tồn kho

1. **Nguyên tắc chung:**
   - Tạo yêu cầu (`PENDING`) và duyệt yêu cầu (`APPROVED`) **không** trừ `materials.stock_quantity`.
   - Tăng số lượng (`PENDING`/`APPROVED`) chỉ kiểm tra `newQuantity <= material.stockQuantity`, **không** trừ `materials.stock_quantity`.
   - **Chỉ khi chuyển trạng thái sang `ISSUED` (Xuất kho) mới trừ `materials.stock_quantity`** một lượng đúng bằng `request.quantity`.
2. **Transaction (`@Transactional`):**
   - `increaseQuantity`: Bao bọc cập nhật `issue_requests` và chèn `quantity_increase_logs` trong cùng một transaction. Nếu lưu log thất bại hoặc có ngoại lệ, toàn bộ thay đổi trên `issue_requests` phải rollback.
   - `issueRequest`: Bao bọc đọc vật tư/yêu cầu, kiểm tra tồn kho, trừ `material.stockQuantity` và cập nhật `issue_requests` trong cùng một transaction. Khi xảy ra lỗi (kể cả thiếu tồn kho), không có thay đổi nào được ghi xuống DB.
   - Có thể cân nhắc khóa bi quan (`PESSIMISTIC_WRITE`) hoặc kiểm tra điều kiện trừ kho an toàn để tránh race condition khi hai yêu cầu cùng xuất một vật tư đồng thời.

---

## 4. Quy tắc Tính tiền

### 4.1. Tiền hàng gốc và Phí tăng thêm (Task 4.2)
- **Tiền hàng gốc:** `baseAmount = initialQuantity * unitPrice` (lưu cố định lúc tạo).
- **Phí tăng thêm mỗi lần tăng (`calculateIncreaseFee`):** Tính theo từng bậc trên `addedUnits = newQuantity - oldQuantity` trong **một lần tăng**, nhân với `request.unitPrice`:
  - Từ đơn vị thứ **1 đến 20**: tính **100%** đơn giá (`unitPrice * 1.0`).
  - Từ đơn vị thứ **21 đến 40**: tính **90%** đơn giá (`unitPrice * 0.9`).
  - Từ đơn vị thứ **41 trở lên** (tối đa 60): tính **80%** đơn giá (`unitPrice * 0.8`).
  - Công thức tham chiếu đã kiểm chứng với `init.sql` (ca `#14`: `addedUnits = 50`, `unitPrice = 6,000` → `20*6,000 + 20*5,400 + 10*4,800 = 276,000`):
    ```text
    tier1 = min(addedUnits, 20)
    tier2 = min(max(addedUnits - 20, 0), 20)
    tier3 = max(addedUnits - 40, 0)
    fee = unitPrice * tier1 + round(unitPrice * 0.9 * tier2) + round(unitPrice * 0.8 * tier3)
    ```
- **Cộng dồn:** `request.addedAmount += fee`.
- **Tổng tiền hàng (`goodsAmount`):** `baseAmount + addedAmount`.

### 4.2. Phí quản lý (`handlingFee`) (Task 4.3 — đối chiếu khớp 9/9 bản ghi `ISSUED` trong `init.sql`)
- Tính **2%** trên tổng tiền hàng (`goodsAmount = baseAmount + addedAmount`), **làm tròn xuống theo bội số 1.000 VND**, và áp dụng **mức tối thiểu 10.000 VND**:
  ```text
  rawHandling = floor((goodsAmount * 0.02) / 1000) * 1000
  handlingFee = max(10000, rawHandling)
  ```
  (Trong số học nguyên: `long twoPercent = (goodsAmount * 2L) / 100L; int floored = (int) ((twoPercent / 1000L) * 1000L); handlingFee = Math.max(10000, floored);`).
- Kiểm chứng trên dữ liệu mẫu `init.sql`:
  - `#13`: `goodsAmount = 2,880,000` → 2% = `57,600` → làm tròn xuống = `57,000`.
  - `#14`: `goodsAmount = 900,000 + 276,000 = 1,176,000` → 2% = `23,520` → làm tròn xuống = `23,000`.
  - `#15`: `goodsAmount = 360,000` → 2% = `7,200` → tối thiểu = `10,000`.
  - `#21`: `goodsAmount = 832,000` → 2% = `16,640` → làm tròn xuống = `16,000`.

### 4.3. Phí giao hàng (`deliveryFee`) và Tổng thanh toán (`totalAmount`) (Task 4.3)
- Mọi giá trị tiền đều tính bằng **đơn vị VND nguyên** (`int`).
- Nếu `deliveryType == PICKUP`: `deliveryFee = 0`.
- Nếu `deliveryType == DOOR`:
  - Căn cứ vào **giá trị tạm tính** (tổng tiền hàng `goodsAmount = baseAmount + addedAmount`):
  - Nếu `goodsAmount >= 1,500,000` VND: `deliveryFee = 0` VND.
  - Nếu `goodsAmount < 1,500,000` VND: `deliveryFee = 30,000` VND.
  - Kiểm chứng trên dữ liệu mẫu `init.sql`: `#14` (`1,176,000`), `#18` (`1,000,000`), `#21` (`832,000`) đều `< 1,500,000` nên có `delivery_fee = 30,000`; `#16` (`2,300,000 >= 1,500,000`) có `delivery_fee = 0`.
- **Tổng thanh toán:**
  ```text
  totalAmount = baseAmount + addedAmount + handlingFee + deliveryFee
  ```
  (Khớp 9/9 bản ghi `ISSUED` trong `init.sql`).

---

## 5. API Contract (Đề xuất thống nhất theo starter-kit)

> Các endpoint đánh dấu `[Đã có]`, `[Mở rộng]`, `[4.1]`, `[4.2]`, `[4.3-Đề xuất]` (xem Mục 8.2 cho các tên endpoint của Task 4.3 chưa có trong file đề bài).

| Nhóm | Method & Path | Query / Body | Response thành công | Lỗi chính |
|---|---|---|---|---|
| Đã có | `GET /api/health` | — | `200 {"ok": true, "today": "YYYY-MM-DD"}` | — |
| Đã có | `GET /api/materials` | — | `200 {"materials": [...]}` | — |
| Đã có + 4.1 | `GET /api/requests` | `?status=...&month=YYYY-MM` | `200 {"requests": [...]}` | `400` status hoặc month sai |
| Đã có + 4.1 | `POST /api/requests` | `{materialId, departmentName, neededDate, quantity}` | `201 {"request": {...}}` | `400` thiếu field / sai ngày / sai `packSize`; `404` material; `409` thiếu tồn |
| 4.1 | `POST /api/requests/{id}/approve` | — | `200 {"request": {...}}` | `404` id; `409` không phải `PENDING` hoặc `neededDate < today` |
| 4.2 | `GET /api/requests/{id}` | — | `200 {"request": {...}, "history": [...]}` | `404` id |
| 4.2 | `POST /api/requests/{id}/increase` | `{"newQuantity": int}` | `200 {"request": {...}, "fee": int, "history": [...]}` | `400` thiếu/`<= old`/`> +60`/sai `packSize`; `404` id; `409` status/quá ngày/lần 4/thiếu tồn |
| 4.3-Đề xuất | `POST /api/requests/{id}/issue` | `{"deliveryType": "PICKUP" \| "DOOR"}` | `200 {"request": {...}}` | `400` `deliveryType` sai; `404` id; `409` chưa `APPROVED` / thiếu tồn kho |
| 4.3-Đề xuất | `GET /api/reports/monthly` | `?month=YYYY-MM` | `200 {"month": "YYYY-MM", "categories": [...]}` | `400` thiếu hoặc sai định dạng `month` |

Mọi response lỗi đều trả JSON theo cấu trúc `ApiErrorResponse`:
```json
{ "error": "Thông báo lỗi mô tả rõ nguyên nhân" }
```

---

## 6. Bảng Validation, Edge Cases và Test Cases tương ứng

| Mã TC | Nhóm | Điều kiện đầu vào / Kịch bản | Kỳ vọng HTTP & Kết quả |
|---|---|---|---|
| `TC-41-01` | 4.1 | Tạo yêu cầu `materialId=1` (`packSize=5`), `quantity=15`, `neededDate=2026-12-24` | `201`, `status=PENDING`, `baseAmount=1,080,000`, tồn kho không đổi |
| `TC-41-02` | 4.1 | Tạo yêu cầu `materialId=1` (`packSize=5`), `quantity=7` (không chia hết 5) | `400 {"error": ...}` |
| `TC-41-03` | 4.1 | Lọc `GET /api/requests?month=2026-12` | `200`, chỉ trả về các yêu cầu có `needed_date` thuộc `2026-12`, **không** gồm `#20`, `#21` (`2025-12`) |
| `TC-41-04` | 4.1 | Lọc `GET /api/requests?status=PENDING&month=2026-12` | `200`, chỉ trả về yêu cầu vừa `PENDING` vừa có `needed_date` thuộc `2026-12` |
| `TC-41-05` | 4.1 | Lọc `month=2026-13`, `month=2026-1`, `month=abc` | `400 {"error": ...}` |
| `TC-41-06` | 4.1 | Duyệt yêu cầu `#1` (`PENDING`, `needed_date=2026-12-18 == TODAY`) | `200`, `status=APPROVED`, `stock_quantity` không đổi |
| `TC-41-07` | 4.1 | Duyệt yêu cầu `#3` (`PENDING`, `needed_date=2026-12-17 < TODAY`) | `409`, giữ nguyên `PENDING` |
| `TC-41-08` | 4.1 | Duyệt yêu cầu `#4` (`APPROVED`) hoặc `#11` (`REJECTED`) hoặc `#13` (`ISSUED`) | `409` |
| `TC-41-09` | 4.1 | Duyệt yêu cầu không tồn tại (`id=9999`) | `404` |
| `TC-42-01` | 4.2 | Tăng số lượng thêm `1..20` đơn vị (ví dụ `#1` từ `20` lên `30`, +10, `unitPrice=72,000`) | `200`, `fee=720,000` (100%), `modifyCount=1`, ghi 1 log mới |
| `TC-42-02` | 4.2 | Tăng số lượng `>= 21` đơn vị (ví dụ `#5` từ `100` lên `150`, +50, `unitPrice=6,000`) | `200`, `fee=20*6000 + 20*5400 + 10*4800 = 276,000`, `modifyCount=1` |
| `TC-42-03` | 4.2 | Tăng vượt quá +60 đơn vị trong 1 lần (ví dụ `#5` từ `100` lên `170`, +70) | `400`, không tăng `modifyCount` |
| `TC-42-04` | 4.2 | Tăng với `newQuantity <= oldQuantity` hoặc `newQuantity` không chia hết `packSize` hoặc thiếu `newQuantity` | `400` |
| `TC-42-05` | 4.2 | Tăng bằng đúng tồn kho (`newQuantity == stockQuantity`, ví dụ `#6` `Muc in HP 05A`, `packSize=1`, `stock=12`, từ `6` lên `12`, +6) | `200`, `quantity=12`, `fee=6,900,000`, `modifyCount=1` |
| `TC-42-06` | 4.2 | Tăng vượt tồn kho (`newQuantity > stockQuantity`, ví dụ `#6` từ `6` lên `13 > 12`, hoặc `#4` từ `10` lên `26 > 25`) | `409` |
| `TC-42-07` | 4.2 | Tăng lần thứ 4 (yêu cầu `#7` đã có `modify_count=3`) | `409`, `modifyCount` vẫn là `3` |
| `TC-42-08` | 4.2 | Tăng yêu cầu đã quá `neededDate` (`#3`) hoặc đã `ISSUED`/`REJECTED` (`#13`, `#11`) | `409` |
| `TC-42-09` | 4.2 | Tăng hoặc xem chi tiết yêu cầu không tồn tại (`id=9999`) | `404` |
| `TC-42-10` | 4.2 | Xem lịch sử `GET /api/requests/{id}` sau 1–3 lần tăng | `200`, danh sách `history` đúng thứ tự và số liệu |
| `TC-43-01` | 4.3 | Xuất kho `PICKUP` có `handlingFee` làm tròn xuống (ví dụ `#9`: `APPROVED`, `qty=30`, `stock=150`, `goodsAmount=2,160,000`) | `200`, `handlingFee=43,000`, `deliveryFee=0`, `totalAmount=2,203,000`, `status=ISSUED`, `issuedDate=TODAY`, tồn kho vật tư `#1` giảm từ `150` xuống `120` |
| `TC-43-02` | 4.3 | Xuất kho có `handlingFee` chạm mức tối thiểu (2% < 10,000, ví dụ duyệt `#2` rồi xuất `PICKUP`, `qty=50`, `goodsAmount=200,000`) | `200`, `handlingFee=10,000`, `deliveryFee=0`, `totalAmount=210,000`, tồn kho vật tư `#2` giảm từ `300` xuống `250` |
| `TC-43-03` | 4.3 | Xuất kho `DOOR` dưới ngưỡng (`#5`: `APPROVED`, `goodsAmount=600,000 < 1,500,000`) và trên ngưỡng (`#4`: `APPROVED`, `goodsAmount=2,500,000 >= 1,500,000`) | `200`, `#5` có `handlingFee=12,000`, `deliveryFee=30,000`, `totalAmount=642,000`; `#4` có `handlingFee=50,000`, `deliveryFee=0`, `totalAmount=2,550,000` |
| `TC-43-03a` | 4.3 | Biên `DOOR` sát ngưỡng dưới **`1,499,999` VND** *(dùng fixture/mock unit test vì đơn giá mẫu đều chẵn nghìn: `unitPrice=1,499,999`, `qty=1`, `packSize=1`, `stock=10`, `APPROVED`)* | `200`, `handlingFee=29,000`, `deliveryFee=30,000`, `totalAmount=1,558,999` |
| `TC-43-03b` | 4.3 | Biên `DOOR` đúng ngưỡng **`1,500,000` VND** *(hợp lệ với vật tư `#7`, `packSize=1`, `unitPrice=250,000`, `stock=25`, `qty=6`, `APPROVED`)* | `200`, `handlingFee=30,000`, `deliveryFee=0`, `totalAmount=1,530,000`, tồn kho vật tư `#7` giảm `6` |
| `TC-43-04` | 4.3 | Xuất kho với `deliveryType` sai (`"EXPRESS"`, `"door"`), hoặc không truyền `deliveryType` | `"EXPRESS"` trả `400`, không trừ kho; không truyền `deliveryType` mặc định `PICKUP` |
| `TC-43-05` | 4.3 | Xuất kho yêu cầu chưa duyệt (`PENDING`), đã `ISSUED`, hoặc `REJECTED` | `409`, không trừ kho |
| `TC-43-06` | 4.3 | Xuất kho khi không đủ tồn kho (`#8`: `APPROVED`, `quantity=40 > stock=30`) | `409`, tồn kho giữ nguyên `30`, trạng thái giữ nguyên `APPROVED` |
| `TC-43-07` | 4.3 | Xuất kho yêu cầu không tồn tại (`id=9999`) | `404` |
| `TC-43-08` | 4.3 | Báo cáo tháng có đủ 3 nhóm và tháng thiếu nhóm (`month=2026-11` chỉ có `#19` nhóm `OFFICE`) | `200`, trả về đủ `OFFICE`, `CLEANING`, `IT` (2 nhóm kia giá trị `0`), lọc theo `issued_date` |
| `TC-43-09` | 4.3 | Báo cáo tháng thiếu tham số `month` hoặc `month=2026-99` / `invalid` | `400` |

---

## 7. Phạm vi không làm (Out of Scope)

- Không thêm chức năng đăng nhập, xác thực, phân quyền (Auth/RBAC).
- Không thêm CRUD vật tư (tạo/sửa/xóa vật tư, nhập kho bổ sung).
- Không tự ý sửa đổi dữ liệu mẫu hiện có trong `stockroom-supply/database/init.sql` hoặc thay đổi ý nghĩa các cột hiện hữu của `materials` và `issue_requests`.
- Không giảm số lượng, không hủy/xóa yêu cầu, không chuyển ngược trạng thái (`ISSUED` → `APPROVED` hoặc `APPROVED` → `PENDING`).
- Không xuất file PDF/Excel/CSV, không gửi email/thông báo ngoài hệ thống.
- Không sửa `sample-agent.diff`.

---

## 8. Các vấn đề chưa được quy định rõ & Quyết định đề xuất

> Theo nguyên tắc không tự âm thầm giả định, mọi điểm nghiệp vụ chưa được quy định rõ trong tài liệu hiện có đều được ghi nhận đầy đủ 4 mục dưới đây.

### 8.1. Tồn kho không đủ tại thời điểm xuất kho (`APPROVED` nhưng `quantity > stockQuantity`)
1. **Vấn đề chưa được đề quy định:** Trong dữ liệu mẫu có yêu cầu `#8` (`status = APPROVED`, `quantity = 40`) nhưng vật tư `6` (`Gang tay cao su`) chỉ còn `stock_quantity = 30`. Ngoài ra có thể xảy ra trường hợp nhiều yêu cầu `PENDING`/`APPROVED` cùng đặt một vật tư, khi một yêu cầu được xuất trước khiến tồn kho không còn đủ cho yêu cầu `APPROVED` còn lại.
2. **Quyết định đề xuất:** Trả về **`409 Conflict`** (ví dụ `{"error": "Not enough stock to issue this request"}`), **không trừ tồn kho một phần** và **giữ nguyên trạng thái `APPROVED`** của yêu cầu (bọc trong `@Transactional`).
3. **Lý do:** Đảm bảo tính toàn vẹn nghiệp vụ và dữ liệu (mỗi yêu cầu chỉ xuất 1 lần đủ số lượng đã duyệt; giữ `APPROVED` giúp kho có thể nhập hàng bổ sung sau này mà không làm sai lệch trạng thái hay mất dấu yêu cầu). Phù hợp với định hướng của chủ đề án.
4. **Test case xác nhận quyết định (`TC-43-06`):**
   - Gọi `POST /api/requests/8/issue` với `{"deliveryType": "PICKUP"}`.
   - Xác nhận response là `409 Conflict` có JSON `{"error": ...}`.
   - Truy vấn lại DB/API xác nhận `material #6` vẫn có `stockQuantity = 30` (không bị trừ một phần) và `request #8` vẫn có `status = APPROVED`, `issuedDate = null`, `totalAmount = 0`.

### 8.2. Đường dẫn API và cấu trúc JSON chi tiết của Task 4.3 (Chưa xác minh từ file đề gốc)
1. **Vấn đề chưa được đề quy định (chưa xác minh do thiếu file đề bài gốc Exam 09 trong workspace):** Trong `sample-agent.diff` chỉ có code tới Task 4.2, và `submission.md` không nêu tên route cụ thể cho chức năng xuất kho và báo cáo tháng (ví dụ `POST /api/requests/{id}/issue`, `GET /api/reports/monthly?month=YYYY-MM` hay `GET /api/reports?month=YYYY-MM`, cũng như tên các trường tổng hợp trong từng item của báo cáo như `category`, `requestCount`, `totalQuantity`, `goodsAmount`, `handlingFee`, `deliveryFee`, `totalAmount`).
2. **Quyết định đề xuất:** Dùng `POST /api/requests/{id}/issue` (nhất quán với `POST /api/requests/{id}/approve` và `POST /api/requests/{id}/increase`) và `GET /api/reports/monthly?month=YYYY-MM` trả về `{"month": "YYYY-MM", "categories": [...]}` với đủ 3 mục `OFFICE`, `CLEANING`, `IT`. **Cần đối chiếu lại tên endpoint và tên field JSON với đề bài gốc Exam 09 trước khi triển khai Task 4.3.**
3. **Lý do:** Nhất quán với phong cách REST và `Map.of(...)` hiện có của starter-kit.
4. **Test case xác nhận quyết định (`TC-43-08`, `TC-43-09`):**
   - Gọi `GET /api/reports/monthly?month=2026-11` kiểm tra HTTP `200` và danh sách `categories` có đủ 3 phần tử `OFFICE`, `CLEANING`, `IT`.

### 8.3. Xuất kho yêu cầu đã `APPROVED` nhưng có `neededDate < TODAY` (Chưa xác minh từ file đề gốc)
1. **Vấn đề chưa được đề quy định:** Task 4.1 cấm duyệt khi `neededDate < TODAY` (`409`), Task 4.2 cấm tăng số lượng khi `neededDate < TODAY` (`409`), nhưng chưa rõ khi một yêu cầu đã được duyệt trước đó nhưng đến hôm nay bị trễ `neededDate < TODAY` thì khi xuất kho (`issue`) có chặn `409` hay vẫn cho phép xuất.
2. **Quyết định đề xuất:** Cho phép xuất kho yêu cầu đã `APPROVED` miễn là còn đủ tồn kho và `deliveryType` hợp lệ (ghi `issuedDate = today`); trừ khi đề bài gốc Exam 09 quy định rõ phải chặn `neededDate < today` khi xuất kho.
3. **Lý do:** `submission.md` mục 4.1 và 4.2 liệt kê rõ ca lỗi "đã qua ngày cần", nhưng mục 4.3 không liệt kê ca lỗi "xuất yêu cầu đã qua ngày cần" (chỉ liệt kê: "cách giao sai, xuất yêu cầu chưa duyệt, xuất khi không đủ tồn kho").
4. **Test case xác nhận quyết định:** Tạo/chỉnh 1 test ca `APPROVED` có `neededDate < today` và xác nhận hành vi nhất quán với quyết định cuối cùng từ đề bài.

### 8.4. Trạng thái `REJECTED` (có cần endpoint `POST /api/requests/{id}/reject` hay không — Chưa xác minh)
1. **Vấn đề chưa được đề quy định:** Enum `RequestStatus` và `init.sql` (`#11`) có trạng thái `REJECTED`, nhưng không thấy nhắc đến API từ chối yêu cầu trong `submission.md` mục 4.1–4.3 hay `sample-agent.diff`.
2. **Quyết định đề xuất:** Không tự ý thêm endpoint `reject` nếu đề bài gốc không yêu cầu (giữ nguyên `REJECTED` phục vụ lọc danh sách và kiểm tra từ chối các thao tác duyệt/tăng/xuất trên bản ghi `#11`).
3. **Lý do:** Tuân thủ nguyên tắc không tự ý mở rộng scope ngoài đề bài.
4. **Test case xác nhận quyết định (`TC-41-08`, `TC-42-08`, `TC-43-05`):** Gọi `approve`, `increase`, `issue` trên yêu cầu `#11` (`REJECTED`) và xác nhận cả 3 đều trả `409 Conflict`.
