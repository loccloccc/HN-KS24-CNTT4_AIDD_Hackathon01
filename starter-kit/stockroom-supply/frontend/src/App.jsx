import { useEffect, useState } from "react";
import {
  approveRequest,
  createRequest,
  fetchHealth,
  fetchMaterials,
  fetchMonthlyReport,
  fetchRequestDetail,
  fetchRequests,
  increaseRequestQuantity,
  issueRequest,
} from "./api/requestsApi";

const INITIAL_FORM = {
  materialId: "1",
  departmentName: "",
  neededDate: "2026-12-24",
  quantity: "10",
};

const STATUS_LABELS = {
  PENDING: "Chờ duyệt",
  APPROVED: "Đã duyệt",
  ISSUED: "Đã xuất",
  REJECTED: "Từ chối",
};

const CATEGORY_LABELS = {
  OFFICE: "Văn phòng phẩm",
  CLEANING: "Vệ sinh",
  IT: "Thiết bị tin học",
};

const DELIVERY_LABELS = {
  PICKUP: "Tự lấy",
  DOOR: "Giao tận nơi",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [materials, setMaterials] = useState([]);
  const [requests, setRequests] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", month: "" });
  const [banner, setBanner] = useState(null);
  const [selectedDetail, setSelectedDetail] = useState(null);
  const [increaseForm, setIncreaseForm] = useState(null);
  const [issueForm, setIssueForm] = useState(null);
  const [reportMonth, setReportMonth] = useState("2026-12");
  const [reportData, setReportData] = useState(null);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, requestsData, materialsData] = await Promise.all([
        fetchHealth(),
        fetchRequests(nextFilters),
        fetchMaterials(),
      ]);
      setToday(healthData.today);
      setRequests(requestsData.requests);
      setMaterials(materialsData.materials);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    refreshList();
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const data = await createRequest({ ...form, materialId: Number(form.materialId), quantity: Number(form.quantity) });
      setBanner({ type: "ok", text: `Đã tạo yêu cầu #${data.request.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  async function handleApprove(id) {
    try {
      await approveRequest(id);
      setBanner({ type: "ok", text: `Đã duyệt yêu cầu #${id}` });
      await refreshList();
      if (selectedDetail?.request?.id === id) {
        const detailData = await fetchRequestDetail(id);
        setSelectedDetail(detailData);
      }
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleViewDetail(id) {
    try {
      const detailData = await fetchRequestDetail(id);
      setSelectedDetail(detailData);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function openIncreaseForm(request) {
    setIncreaseForm({
      id: request.id,
      materialName: request.material?.name || "",
      packSize: request.material?.packSize || 1,
      stockQuantity: request.material?.stockQuantity ?? 0,
      currentQuantity: request.quantity,
      newQuantity: String(request.quantity + (request.material?.packSize || 1)),
    });
    await handleViewDetail(request.id);
  }

  async function handleIncreaseSubmit(event) {
    event.preventDefault();
    if (!increaseForm) return;
    try {
      const parsedQuantity = increaseForm.newQuantity === "" ? null : Number(increaseForm.newQuantity);
      const data = await increaseRequestQuantity(increaseForm.id, parsedQuantity);
      setBanner({
        type: "ok",
        text: `Đã tăng số lượng yêu cầu #${increaseForm.id} lên ${data.request.quantity} (phí tăng thêm: ${money(data.fee)})`,
      });
      setSelectedDetail({ request: data.request, history: data.history });
      setIncreaseForm(null);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function openIssueForm(request) {
    setIncreaseForm(null);
    setIssueForm({
      id: request.id,
      materialName: request.material?.name || "",
      quantity: request.quantity,
      stockQuantity: request.material?.stockQuantity ?? 0,
      goodsAmount: request.baseAmount + request.addedAmount,
      deliveryType: "PICKUP",
    });
  }

  async function handleIssueSubmit(event) {
    event.preventDefault();
    if (!issueForm) return;
    try {
      const data = await issueRequest(issueForm.id, issueForm.deliveryType);
      setBanner({
        type: "ok",
        text: `Đã xuất kho yêu cầu #${issueForm.id} (${DELIVERY_LABELS[data.request.deliveryType] || data.request.deliveryType} · Tổng thanh toán: ${money(data.request.totalAmount)})`,
      });
      const issuedId = issueForm.id;
      setIssueForm(null);
      await refreshList();
      if (selectedDetail?.request?.id === issuedId) {
        const detailData = await fetchRequestDetail(issuedId);
        setSelectedDetail(detailData);
      }
      if (reportData) {
        const updatedReport = await fetchMonthlyReport(reportData.month);
        setReportData(updatedReport);
      }
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleLoadReport(event) {
    event.preventDefault();
    try {
      const data = await fetchMonthlyReport(reportMonth);
      setReportData(data);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  return (
    <div>
      <h1>StockRoom</h1>
      <div className="meta">Quản lý xuất kho vật tư · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Vật tư trong kho</h3>
        <table>
          <thead>
            <tr><th>ID</th><th>Vật tư</th><th>Loại</th><th>Quy cách</th><th>Đơn giá</th><th>Tồn kho</th></tr>
          </thead>
          <tbody>
            {materials.map((material) => (
              <tr key={material.id}>
                <td>{material.id}</td>
                <td>{material.name}</td>
                <td>{CATEGORY_LABELS[material.category] || material.category}</td>
                <td>{material.packSize} {material.unit}</td>
                <td>{money(material.unitPrice)}</td>
                <td>{material.stockQuantity} {material.unit}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="card">
        <h3>Tạo yêu cầu xuất kho</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.materialId} onChange={(e) => setForm({ ...form, materialId: e.target.value })}>
            {materials.map((material) => (
              <option key={material.id} value={material.id}>
                {material.name} (quy cách {material.packSize})
              </option>
            ))}
          </select>
          <input
            placeholder="Phòng ban"
            value={form.departmentName}
            onChange={(e) => setForm({ ...form, departmentName: e.target.value })}
          />
          <span />
          <label>
            Ngày cần <input type="date" value={form.neededDate} onChange={(e) => setForm({ ...form, neededDate: e.target.value })} />
          </label>
          <label>
            Số lượng <input type="number" min="1" value={form.quantity} onChange={(e) => setForm({ ...form, quantity: e.target.value })} />
          </label>
          <button type="submit">Tạo yêu cầu</button>
        </form>
      </div>

      <div className="card">
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <input
            type="month"
            aria-label="Lọc theo tháng"
            value={filters.month}
            onChange={(e) => changeFilter("month", e.target.value)}
          />
          {(filters.status || filters.month) && (
            <button
              type="button"
              className="secondary"
              onClick={() => {
                const reset = { status: "", month: "" };
                setFilters(reset);
                refreshList(reset);
              }}
            >
              Xóa lọc
            </button>
          )}
        </div>
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Vật tư</th><th>Phòng ban</th><th>Ngày cần</th><th>Số lượng</th><th>Lần tăng</th><th>Tiền hàng</th><th>Tổng cộng</th><th>Trạng thái</th><th>Thao tác</th>
            </tr>
          </thead>
          <tbody>
            {requests.map((request) => (
              <tr key={request.id}>
                <td>{request.id}</td>
                <td>{request.material?.name}</td>
                <td>{request.departmentName}</td>
                <td>{request.neededDate}</td>
                <td>{request.quantity}</td>
                <td>{request.modifyCount}/3</td>
                <td>{money(request.baseAmount + request.addedAmount)}</td>
                <td>{request.status === "ISSUED" ? money(request.totalAmount) : "—"}</td>
                <td>{STATUS_LABELS[request.status] || request.status}</td>
                <td>
                  <div className="actions-cell">
                    {request.status === "PENDING" && (
                      <button type="button" onClick={() => handleApprove(request.id)}>
                        Duyệt
                      </button>
                    )}
                    {(request.status === "PENDING" || request.status === "APPROVED") && (
                      <button type="button" onClick={() => openIncreaseForm(request)}>
                        Tăng SL
                      </button>
                    )}
                    {request.status === "APPROVED" && (
                      <button type="button" onClick={() => openIssueForm(request)}>
                        Xuất kho
                      </button>
                    )}
                    <button type="button" className="secondary" onClick={() => handleViewDetail(request.id)}>
                      Chi tiết
                    </button>
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      {issueForm && (
        <div className="card">
          <h3>Xuất kho yêu cầu #{issueForm.id}</h3>
          <div className="meta">
            Vật tư: {issueForm.materialName} · Số lượng xuất: {issueForm.quantity} · Tồn kho hiện tại: {issueForm.stockQuantity} · Tiền hàng: {money(issueForm.goodsAmount)}
          </div>
          <form className="filter-row" onSubmit={handleIssueSubmit}>
            <select
              aria-label="Phương thức nhận hàng"
              value={issueForm.deliveryType}
              onChange={(e) => setIssueForm({ ...issueForm, deliveryType: e.target.value })}
            >
              <option value="PICKUP">Tự lấy (PICKUP - Miễn phí)</option>
              <option value="DOOR">Giao tận nơi (DOOR - 30.000 VND, miễn phí từ 1.500.000 VND)</option>
            </select>
            <button type="submit">Xác nhận xuất kho</button>
            <button type="button" className="secondary" onClick={() => setIssueForm(null)}>
              Hủy
            </button>
          </form>
        </div>
      )}

      {increaseForm && (
        <div className="card">
          <h3>Tăng số lượng yêu cầu #{increaseForm.id}</h3>
          <div className="meta">
            Vật tư: {increaseForm.materialName} · Hiện tại: {increaseForm.currentQuantity} · Quy cách: {increaseForm.packSize} · Tồn kho: {increaseForm.stockQuantity} · Tăng thêm tối đa 60 đơn vị/lần
          </div>
          <form className="filter-row" onSubmit={handleIncreaseSubmit}>
            <input
              type="number"
              aria-label="Số lượng mới"
              value={increaseForm.newQuantity}
              onChange={(e) => setIncreaseForm({ ...increaseForm, newQuantity: e.target.value })}
            />
            <button type="submit">Xác nhận tăng</button>
            <button type="button" className="secondary" onClick={() => setIncreaseForm(null)}>
              Hủy
            </button>
          </form>
        </div>
      )}

      {selectedDetail && (
        <div className="card">
          <div className="detail-header">
            <h3>Chi tiết &amp; Lịch sử tăng số lượng — Yêu cầu #{selectedDetail.request.id}</h3>
            <button type="button" className="secondary" onClick={() => setSelectedDetail(null)}>
              Đóng
            </button>
          </div>
          <div className="meta">
            Vật tư: {selectedDetail.request.material?.name} · Phòng ban: {selectedDetail.request.departmentName} · Trạng thái:{" "}
            {STATUS_LABELS[selectedDetail.request.status] || selectedDetail.request.status} · Số lần tăng:{" "}
            {selectedDetail.request.modifyCount}/3 · Tiền gốc: {money(selectedDetail.request.baseAmount)} · Phí tăng thêm:{" "}
            {money(selectedDetail.request.addedAmount)}
            {selectedDetail.request.status === "ISSUED" && (
              <>
                {" "}
                · Cách giao: {DELIVERY_LABELS[selectedDetail.request.deliveryType] || selectedDetail.request.deliveryType} · Phí QL:{" "}
                {money(selectedDetail.request.handlingFee)} · Phí giao: {money(selectedDetail.request.deliveryFee)} · Tổng thanh toán:{" "}
                {money(selectedDetail.request.totalAmount)} · Ngày xuất: {selectedDetail.request.issuedDate}
              </>
            )}
          </div>
          {selectedDetail.history.length === 0 ? (
            <div className="meta">Chưa có lịch sử tăng số lượng.</div>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th><th>SL cũ</th><th>SL mới</th><th>Tăng thêm</th><th>Phí tăng thêm</th><th>Ngày tạo</th>
                </tr>
              </thead>
              <tbody>
                {selectedDetail.history.map((log, index) => (
                  <tr key={log.id || index}>
                    <td>{index + 1}</td>
                    <td>{log.oldQuantity}</td>
                    <td>{log.newQuantity}</td>
                    <td>+{log.addedQuantity}</td>
                    <td>{money(log.fee)}</td>
                    <td>{log.createdAt}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <h3>Báo cáo xuất kho theo tháng (theo ngày xuất)</h3>
        <form className="filter-row" onSubmit={handleLoadReport}>
          <input
            type="month"
            aria-label="Tháng báo cáo"
            value={reportMonth}
            onChange={(e) => setReportMonth(e.target.value)}
          />
          <button type="submit">Xem báo cáo</button>
        </form>
        {reportData && (
          <table>
            <thead>
              <tr>
                <th>Nhóm vật tư</th><th>Số phiếu</th><th>Tổng SL</th><th>Tiền hàng</th><th>Phí quản lý</th><th>Phí giao hàng</th><th>Tổng thanh toán</th>
              </tr>
            </thead>
            <tbody>
              {reportData.categories.map((item) => (
                <tr key={item.category}>
                  <td>{CATEGORY_LABELS[item.category] || item.category} ({item.category})</td>
                  <td>{item.requestCount}</td>
                  <td>{item.totalQuantity}</td>
                  <td>{money(item.goodsAmount)}</td>
                  <td>{money(item.handlingFee)}</td>
                  <td>{money(item.deliveryFee)}</td>
                  <td>{money(item.totalAmount)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}
