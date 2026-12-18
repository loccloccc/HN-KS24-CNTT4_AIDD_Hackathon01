# AGENTS.md — Quy ước dự án StockRoom (Hackathon 01 – Exam 09)

Tài liệu này quy định các nguyên tắc kỹ thuật, kiến trúc và phạm vi bắt buộc khi phát triển dự án **StockRoom** bằng AI agent. Mọi thay đổi phải tuân thủ tài liệu này cùng với đặc tả tại `docs/specs/stockroom.md` và kế hoạch tại `docs/plans/stockroom.md`.

---

## 1. Cấu trúc kho mã nguồn

- `stockroom-supply/backend/` — Spring Boot REST API
- `stockroom-supply/frontend/` — React + Vite SPA
- `stockroom-supply/database/init.sql` — Script khởi tạo schema và dữ liệu mẫu MySQL (`stockroom_db`)
- `sample-agent.diff` — File diff mẫu dùng cho phản biện ở Task 4.4 (**tuyệt đối không chỉnh sửa**)
- `submission.md` — Phiếu nộp bài (chỉ cập nhật khi thực hiện Task 4.4/4.5)
- `docs/specs/stockroom.md` — Đặc tả nghiệp vụ và API
- `docs/plans/stockroom.md` — Kế hoạch triển khai theo từng task

---

## 2. Ngăn xếp công nghệ (Tech Stack)

- **Backend:** Java 17, Spring Boot `3.3.5`, Gradle (dùng wrapper `gradlew` / `gradlew.bat`), Spring Web, Spring Data JPA, JUnit 5 (`spring-boot-starter-test`).
- **Database:** MySQL (`stockroom_db`), Hibernate `spring.jpa.hibernate.ddl-auto=update`, `spring.jpa.open-in-view=false`.
- **Frontend:** React `18` (`^18.3.1`), Vite `^5.4.10`, JavaScript (`.jsx` / `.js`), CSS thuần (`src/styles.css`), Fetch API (`src/api/requestsApi.js`).
- **Cấu hình môi trường:** Đọc từ `stockroom-supply/.env` (dựa trên `stockroom-supply/.env.example`), bao gồm `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `STOCKROOM_TODAY` (mặc định `2026-12-18`).

---

## 3. Kiến trúc và quy ước mã nguồn

### 3.1. Phân lớp Backend
Tuân thủ đúng kiến trúc phân lớp hiện có trong `com.stockroom`:
- `controller/` (`@RestController`, `@RequestMapping("/api/...")`) — Chỉ nhận request, gọi service, trả `ResponseEntity` hoặc `Map<String, ...>` đúng format JSON của starter-kit. Không đặt logic nghiệp vụ hoặc truy vấn DB trong controller.
- `service/` (`@Service`) — Chứa toàn bộ logic nghiệp vụ, validate dữ liệu đầu vào, kiểm tra điều kiện trạng thái, tính phí, quản lý transaction (`@Transactional`).
- `repository/` (`JpaRepository`) — Truy vấn dữ liệu qua Spring Data JPA.
- `model/` (`@Entity`, enum) — Ánh xạ bảng và enum (`Material`, `IssueRequest`, `MaterialCategory`, `RequestStatus`, `DeliveryType`, và entity lịch sử tăng số lượng nếu Task 4.2 yêu cầu).
- `dto/` — Request/Response DTO (ví dụ `CreateIssueRequest`, `ApiErrorResponse`).
- `exception/` — `ApiException` và `GlobalExceptionHandler`.
- `config/` — Cấu hình CORS (`CorsConfig`).

### 3.2. Frontend
- Giữ nguyên cấu trúc giao tiếp API qua `stockroom-supply/frontend/src/api/requestsApi.js` (dùng `parseResponse` bắt `data.error`).
- Giữ nguyên bố cục giao diện, ngôn ngữ tiếng Việt và style CSS hiện có trong `App.jsx` và `styles.css`; chỉ bổ sung UI phục vụ đúng các task trong đặc tả.
- Không thêm thư viện UI/state bên ngoài (như Redux, Tailwind, Axios, MUI...) khi không cần thiết.

---

## 4. Ràng buộc phát triển & Bảo vệ dữ liệu

1. **Giữ nguyên kiến trúc và quy ước hiện có:** Không tái cấu trúc toàn bộ package, không đổi cổng (`8080` backend, `5173` frontend), không đổi đường dẫn `/api/...` đã có.
2. **Không viết lại chức năng đã có nếu không cần thiết:** Giữ nguyên các API và luồng hoạt động sẵn có (`/api/health`, `/api/materials`, tạo yêu cầu và lọc `status`), chỉ mở rộng tại đúng điểm yêu cầu của Task 4.1–4.3.
3. **Không tự ý thay đổi `.env`, schema/database hoặc dữ liệu seed ngoài phạm vi đề:**
   - Không tự ý chỉnh sửa `stockroom-supply/.env` (trừ khi người dùng cấu hình môi trường cục bộ), cấu trúc các bảng `materials`, `issue_requests` hay 8 vật tư + 22 yêu cầu mẫu trong `stockroom-supply/database/init.sql`.
   - Khi cần lưu lịch sử tăng số lượng (Task 4.2), tạo bảng/entity mới chuyên biệt (ví dụ `quantity_increase_logs`), không thay đổi ý nghĩa các cột có sẵn.
4. **Không sửa `sample-agent.diff` hoặc `submission.md` ngoài phạm vi task:** `sample-agent.diff` là đầu vào đề bài để phân tích ở Task 4.4; `submission.md` chỉ cập nhật khi thực hiện Task 4.4/4.5.
5. **Không commit các tệp/thư mục bị cấm:** Tuyệt đối không đưa `.env`, `stockroom-supply/.env`, `build/`, `.gradle/`, `stockroom-supply/backend/build/`, `stockroom-supply/backend/.gradle/`, `node_modules/`, `stockroom-supply/frontend/node_modules/`, `dist/`, `stockroom-supply/frontend/dist/`, `.idea/`, `*.log`, `*.iml` vào Git.
6. **Tuân thủ tài liệu và phạm vi trước khi code:**
   - Bắt buộc đọc kỹ `docs/specs/stockroom.md` và `docs/plans/stockroom.md` trước khi triển khai từng task.
   - Làm tuần tự từng task (4.1 → 4.2 → 4.3 → 4.4), không gộp nhiều task cùng lúc; chỉ chuyển sang task tiếp theo khi task hiện tại đã được kiểm tra và xác nhận.
   - Chỉ làm đúng các yêu cầu trong đề bài và `docs/specs/stockroom.md`. Không tự thêm tính năng ngoài đề (xác thực người dùng, phân quyền, xóa/sửa vật tư, xuất Excel/PDF, v.v.).

---

## 5. Quy tắc Validation, Xử lý lỗi và Transaction

- **Mọi nghiệp vụ phải được validate ở backend:** Không dựa vào validation phía frontend (HTML `min`, `required`, disabled button...) để thay thế kiểm tra ở `Service`.
- **Chuẩn HTTP Status & JSON Error Format:**
  - Mọi lỗi nghiệp vụ ném `new ApiException(HttpStatus.<CODE>, "<message>")` để `GlobalExceptionHandler` trả về JSON đúng chuẩn:
    ```json
    { "error": "<message>" }
    ```
  - Quy ước HTTP status:
    - `200 OK`: Truy vấn, duyệt, tăng số lượng, xuất kho, báo cáo thành công.
    - `201 Created`: Tạo mới yêu cầu xuất kho thành công.
    - `400 Bad Request`: Thiếu hoặc sai định dạng tham số/payload, sai quy cách (`packSize`), số lượng không hợp lệ, `month` sai định dạng `YYYY-MM`, `deliveryType` không hợp lệ, JSON lỗi.
    - `404 Not Found`: Không tìm thấy `Material` hoặc `IssueRequest` theo `id`.
    - `409 Conflict`: Vi phạm trạng thái hoặc điều kiện nghiệp vụ/tồn kho (duyệt yêu cầu không ở `PENDING`, ngày cần `< today`, vượt quá số lần tăng tối đa `3`, thiếu tồn kho khi tạo/tăng/xuất kho, xuất yêu cầu chưa `APPROVED`).
- **Transaction & Concurrency:** Các thao tác thay đổi đồng thời nhiều bảng hoặc đọc-kiểm-tra-cập-nhật tồn kho (tăng số lượng + ghi log, xuất kho + trừ `stock_quantity`) phải đặt trong `@Transactional` để đảm bảo nguyên tử (atomic), không trừ kho một phần khi có lỗi.
- **Ngày hệ thống (`TODAY`):** Luôn lấy từ `IssueRequestService.getToday()` (cấu hình qua `stockroom.today` / `STOCKROOM_TODAY`), không gọi trực tiếp `LocalDate.now()` rải rác trong code.

---

## 6. Kiểm thử và Tiêu chuẩn hoàn thành (Definition of Done)

1. **Viết test tự động đầy đủ:** Viết unit/integration test bằng JUnit 5 trong `stockroom-supply/backend/src/test/java/com/stockroom/` cho tất cả nghiệp vụ mới (Task 4.1, 4.2, 4.3) và các edge cases đã liệt kê trong `docs/specs/stockroom.md`.
2. **Kiểm tra bắt buộc trước khi kết thúc mỗi task (Windows PowerShell):**
   - Chạy test backend thành công (từ `stockroom-supply/backend/`):
     - PowerShell: `Set-Location stockroom-supply/backend; .\gradlew.bat test`
     - macOS/Linux: `./gradlew test`
   - Chạy build frontend thành công (từ `stockroom-supply/frontend/`):
     - PowerShell: `Set-Location stockroom-supply/frontend; npm run build`
3. **Báo cáo trung thực kết quả kiểm thử:** Chỉ báo cáo test/build thành công sau khi đã chạy thực tế trên code sau lần sửa cuối cùng và quan sát đủ kết quả pass; tuyệt đối không khẳng định test thành công nếu chưa chạy.
4. **Kiểm tra `git status` và `git diff`:** Đảm bảo không sửa `sample-agent.diff`, không dính file `.env`/build artifacts và không sửa file ngoài phạm vi.
