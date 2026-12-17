import { useCallback, useEffect, useState } from "react";

const INITIAL_FORM = {
  petName: "",
  ownerName: "",
  kennelType: "SMALL",
  checkInDate: "2026-12-24",
  nights: 2,
};

function formatVnd(amount) {
  if (amount === null || amount === undefined) return "-";
  return `${Number(amount).toLocaleString("vi-VN")} đ`;
}

async function parseJsonSafe(res) {
  try {
    return await res.json();
  } catch {
    return {};
  }
}

export default function App() {
  const [today, setToday] = useState("...");
  const [stays, setStays] = useState([]);
  const [loadingStays, setLoadingStays] = useState(false);
  const [form, setForm] = useState(INITIAL_FORM);
  const [statusFilter, setStatusFilter] = useState("");
  const [petNameFilter, setPetNameFilter] = useState("");
  const [reportDate, setReportDate] = useState("2026-12-26");
  const [report, setReport] = useState(null);
  const [banner, setBanner] = useState(null);

  // Active modals / panels
  const [rescheduleTarget, setRescheduleTarget] = useState(null);
  const [newCheckInDate, setNewCheckInDate] = useState("");
  const [completeTarget, setCompleteTarget] = useState(null);
  const [loyaltyCode, setLoyaltyCode] = useState("");
  const [historyData, setHistoryData] = useState(null);

  const loadStays = useCallback(async (petName = petNameFilter, status = statusFilter) => {
    setLoadingStays(true);
    try {
      const params = new URLSearchParams();
      if (petName) params.set("petName", petName);
      if (status) params.set("status", status);
      const query = params.toString() ? `?${params.toString()}` : "";
      const res = await fetch(`/api/stays${query}`);
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Không thể tải danh sách đơn." });
        return;
      }
      setStays(Array.isArray(data) ? data : []);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi tải danh sách đơn." });
    } finally {
      setLoadingStays(false);
    }
  }, [petNameFilter, statusFilter]);

  const loadReport = useCallback(async (dateValue = reportDate) => {
    try {
      const params = new URLSearchParams();
      if (dateValue) params.set("date", dateValue);
      const res = await fetch(`/api/reports/daily?${params.toString()}`);
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setReport(null);
        setBanner({ type: "err", text: data.error || "Không thể tải báo cáo ngày." });
        return;
      }
      setReport(data);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi tải báo cáo ngày." });
    }
  }, [reportDate]);

  useEffect(() => {
    fetch("/api/health")
      .then((res) => res.json())
      .then((data) => setToday(data.today || "2026-12-20"))
      .catch(() => setBanner({ type: "err", text: "Chưa kết nối được Backend tại cổng 8080." }));

    loadStays("", "");
    loadReport("2026-12-26");
  }, []);

  async function handleCreateStay(e) {
    e.preventDefault();
    setBanner(null);
    try {
      const res = await fetch("/api/stays", {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({
          petName: form.petName,
          ownerName: form.ownerName,
          kennelType: form.kennelType,
          checkInDate: form.checkInDate,
          nights: Number(form.nights),
        }),
      });
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Tạo đơn thất bại." });
        return;
      }
      setBanner({
        type: "ok",
        text: `Đã tạo đơn #${data.id} cho ${data.petName} (${formatVnd(data.totalPrice)}).`,
      });
      setForm(INITIAL_FORM);
      await Promise.all([loadStays(petNameFilter, statusFilter), loadReport(reportDate)]);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi tạo đơn mới." });
    }
  }

  async function handleCancelStay(stay) {
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${stay.id}/cancel`, { method: "POST" });
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Huỷ đơn thất bại." });
        return;
      }
      setBanner({ type: "ok", text: `Đã huỷ đơn #${data.id} (${data.petName}).` });
      await Promise.all([loadStays(petNameFilter, statusFilter), loadReport(reportDate)]);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi huỷ đơn." });
    }
  }

  function openReschedule(stay) {
    setBanner(null);
    setCompleteTarget(null);
    setRescheduleTarget(stay);
    setNewCheckInDate(stay.checkInDate);
  }

  async function handleRescheduleSubmit(e) {
    e.preventDefault();
    if (!rescheduleTarget) return;
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${rescheduleTarget.id}/reschedule`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ newDate: newCheckInDate }),
      });
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Đổi lịch thất bại." });
        return;
      }
      setBanner({
        type: "ok",
        text: `Đã đổi lịch đơn #${data.stay.id} sang ${data.stay.checkInDate}. Phí lần đổi: ${formatVnd(data.fee)}.`,
      });
      setRescheduleTarget(null);
      setHistoryData({ stay: data.stay, history: data.history || [] });
      await Promise.all([loadStays(petNameFilter, statusFilter), loadReport(reportDate)]);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi đổi lịch." });
    }
  }

  async function openHistory(stay) {
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${stay.id}/history`);
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Không thể tải lịch sử đổi lịch." });
        return;
      }
      setHistoryData(data);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi tải lịch sử đổi lịch." });
    }
  }

  function openComplete(stay) {
    setBanner(null);
    setRescheduleTarget(null);
    setCompleteTarget(stay);
    setLoyaltyCode("");
  }

  async function handleCompleteSubmit(e) {
    e.preventDefault();
    if (!completeTarget) return;
    setBanner(null);
    try {
      const res = await fetch(`/api/stays/${completeTarget.id}/complete`, {
        method: "POST",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify({ loyaltyCode }),
      });
      const data = await parseJsonSafe(res);
      if (!res.ok) {
        setBanner({ type: "err", text: data.error || "Hoàn tất đơn thất bại." });
        return;
      }
      setBanner({
        type: "ok",
        text: `Đã hoàn tất đơn #${data.id} (${data.petName}). Giảm giá: ${formatVnd(data.discount)} — Thực thu: ${formatVnd(data.finalAmount)}.`,
      });
      setCompleteTarget(null);
      setLoyaltyCode("");
      await Promise.all([loadStays(petNameFilter, statusFilter), loadReport(reportDate)]);
    } catch {
      setBanner({ type: "err", text: "Lỗi kết nối khi hoàn tất đơn." });
    }
  }

  return (
    <div>
      <h1>PawCare - Quản lý lịch lưu trú thú cưng</h1>
      <div className="meta">Ngày hệ thống (TODAY): {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn lưu trú mới</h3>
        <form className="form-grid" onSubmit={handleCreateStay}>
          <input
            placeholder="Tên thú cưng"
            value={form.petName}
            onChange={(e) => setForm({ ...form, petName: e.target.value })}
            required
          />
          <input
            placeholder="Tên chủ nuôi"
            value={form.ownerName}
            onChange={(e) => setForm({ ...form, ownerName: e.target.value })}
            required
          />
          <select
            value={form.kennelType}
            onChange={(e) => setForm({ ...form, kennelType: e.target.value })}
          >
            <option value="SMALL">Chuồng SMALL (200.000/đêm)</option>
            <option value="LARGE">Chuồng LARGE (250.000/đêm)</option>
          </select>
          <input
            type="date"
            value={form.checkInDate}
            onChange={(e) => setForm({ ...form, checkInDate: e.target.value })}
            required
          />
          <input
            type="number"
            min="1"
            max="30"
            value={form.nights}
            onChange={(e) => setForm({ ...form, nights: e.target.value })}
            required
          />
          <button type="submit">Đặt lịch</button>
        </form>
      </div>

      <div className="card">
        <h3>Danh sách đơn lưu trú</h3>
        <div className="filter-row">
          <input
            placeholder="Tìm theo tên thú cưng..."
            value={petNameFilter}
            onChange={(e) => setPetNameFilter(e.target.value)}
          />
          <select value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            <option value="BOOKED">BOOKED</option>
            <option value="CANCELLED">CANCELLED</option>
            <option value="COMPLETED">COMPLETED</option>
          </select>
          <button type="button" onClick={() => loadStays(petNameFilter, statusFilter)}>
            Lọc
          </button>
          <button
            type="button"
            className="secondary"
            onClick={() => {
              setPetNameFilter("");
              setStatusFilter("");
              loadStays("", "");
            }}
          >
            Đặt lại
          </button>
        </div>

        <div className="table-wrap">
          <table>
            <thead>
              <tr>
                <th>ID</th>
                <th>Thú cưng</th>
                <th>Chủ nuôi</th>
                <th>Chuồng</th>
                <th>Ngày nhận</th>
                <th>Số đêm</th>
                <th>Tổng tiền</th>
                <th>Phí đổi</th>
                <th>Lần đổi</th>
                <th>Giảm giá / Thực thu</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loadingStays ? (
                <tr>
                  <td colSpan="12">Đang tải dữ liệu...</td>
                </tr>
              ) : stays.length === 0 ? (
                <tr>
                  <td colSpan="12">Không có đơn lưu trú nào phù hợp.</td>
                </tr>
              ) : (
                stays.map((stay) => (
                  <tr key={stay.id}>
                    <td>{stay.id}</td>
                    <td>{stay.petName}</td>
                    <td>{stay.ownerName}</td>
                    <td>{stay.kennelType}</td>
                    <td>{stay.checkInDate}</td>
                    <td>{stay.nights}</td>
                    <td>{formatVnd(stay.totalPrice)}</td>
                    <td>{formatVnd(stay.totalFee || 0)}</td>
                    <td>{stay.rescheduleCount || 0}</td>
                    <td>
                      {stay.status === "COMPLETED"
                        ? `${formatVnd(stay.discount || 0)} / ${formatVnd(
                            stay.finalAmount ?? stay.totalPrice + (stay.totalFee || 0) - (stay.discount || 0)
                          )}`
                        : "-"}
                    </td>
                    <td>
                      <span className={`badge ${stay.status.toLowerCase()}`}>{stay.status}</span>
                    </td>
                    <td className="actions-cell">
                      {stay.status === "BOOKED" && (
                        <>
                          <button
                            type="button"
                            className="secondary small"
                            onClick={() => openReschedule(stay)}
                          >
                            Đổi lịch
                          </button>
                          <button
                            type="button"
                            className="success small"
                            onClick={() => openComplete(stay)}
                          >
                            Hoàn tất
                          </button>
                          <button
                            type="button"
                            className="small"
                            onClick={() => handleCancelStay(stay)}
                          >
                            Huỷ
                          </button>
                        </>
                      )}
                      <button
                        type="button"
                        className="outline small"
                        onClick={() => openHistory(stay)}
                      >
                        Lịch sử
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>

      {rescheduleTarget && (
        <div className="card highlight-card">
          <h3>
            Đổi ngày nhận chuồng – Đơn #{rescheduleTarget.id} ({rescheduleTarget.petName})
          </h3>
          <div className="meta">
            Chuồng: {rescheduleTarget.kennelType} | Ngày hiện tại: {rescheduleTarget.checkInDate} |
            Đã đổi: {rescheduleTarget.rescheduleCount || 0}/2 lần
          </div>
          <form className="filter-row" onSubmit={handleRescheduleSubmit}>
            <input
              type="date"
              value={newCheckInDate}
              onChange={(e) => setNewCheckInDate(e.target.value)}
              required
            />
            <button type="submit">Xác nhận đổi lịch</button>
            <button
              type="button"
              className="secondary"
              onClick={() => setRescheduleTarget(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {completeTarget && (
        <div className="card highlight-card">
          <h3>
            Hoàn tất đơn & Thanh toán – Đơn #{completeTarget.id} ({completeTarget.petName})
          </h3>
          <div className="meta">
            Số đêm: {completeTarget.nights} | Tiền gốc: {formatVnd(completeTarget.totalPrice)} |
            Phí đổi lịch: {formatVnd(completeTarget.totalFee || 0)}
          </div>
          <form className="filter-row" onSubmit={handleCompleteSubmit}>
            <input
              placeholder="Mã ưu đãi (tuỳ chọn, VD: PAW10)"
              value={loyaltyCode}
              onChange={(e) => setLoyaltyCode(e.target.value)}
            />
            <button type="submit" className="success">
              Xác nhận hoàn tất
            </button>
            <button
              type="button"
              className="secondary"
              onClick={() => setCompleteTarget(null)}
            >
              Đóng
            </button>
          </form>
        </div>
      )}

      {historyData && (
        <div className="card">
          <div className="card-header-row">
            <h3>
              Lịch sử đổi lịch – Đơn #{historyData.stay.id} ({historyData.stay.petName})
            </h3>
            <button type="button" className="secondary small" onClick={() => setHistoryData(null)}>
              Đóng
            </button>
          </div>
          {historyData.history.length === 0 ? (
            <div className="meta">Đơn này chưa có lịch sử đổi lịch.</div>
          ) : (
            <table>
              <thead>
                <tr>
                  <th>Lần</th>
                  <th>Ngày cũ</th>
                  <th>Ngày mới</th>
                  <th>Số ngày báo trước</th>
                  <th>Phí đổi</th>
                  <th>Ngày thực hiện</th>
                </tr>
              </thead>
              <tbody>
                {historyData.history.map((item, idx) => (
                  <tr key={item.id}>
                    <td>{idx + 1}</td>
                    <td>{item.oldDate}</td>
                    <td>{item.newDate}</td>
                    <td>{item.daysBefore}</td>
                    <td>{formatVnd(item.fee)}</td>
                    <td>{item.rescheduledOn}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </div>
      )}

      <div className="card">
        <h3>Báo cáo công suất và doanh thu theo ngày</h3>
        <div className="filter-row">
          <input type="date" value={reportDate} onChange={(e) => setReportDate(e.target.value)} />
          <button type="button" onClick={() => loadReport(reportDate)}>
            Xem báo cáo
          </button>
        </div>

        {report && (
          <div className="report-grid">
            <div className="report-box">
              <h4>Công suất chuồng BOOKED ({report.date})</h4>
              <p>
                <strong>SMALL:</strong> {report.capacity.SMALL.used}/{report.capacity.SMALL.max} đã
                dùng — Còn trống: <strong>{report.capacity.SMALL.available}</strong>
              </p>
              <p>
                <strong>LARGE:</strong> {report.capacity.LARGE.used}/{report.capacity.LARGE.max} đã
                dùng — Còn trống: <strong>{report.capacity.LARGE.available}</strong>
              </p>
            </div>
            <div className="report-box">
              <h4>Doanh thu đơn COMPLETED ({report.date})</h4>
              <p>
                Số đơn hoàn tất: <strong>{report.revenue.completedCount}</strong>
              </p>
              <p>
                Doanh thu gốc: <strong>{formatVnd(report.revenue.baseRevenue)}</strong>
              </p>
              <p>
                Tổng phí đổi lịch: <strong>{formatVnd(report.revenue.totalRescheduleFee)}</strong>
              </p>
              <p>
                Tổng giảm giá: <strong>{formatVnd(report.revenue.totalDiscount)}</strong>
              </p>
              <p>
                Doanh thu thực thu: <strong>{formatVnd(report.revenue.netRevenue)}</strong>
              </p>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
