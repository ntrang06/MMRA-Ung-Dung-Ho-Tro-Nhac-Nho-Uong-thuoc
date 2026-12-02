import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { FeedbackItem } from "../types";

export function FeedbackPage() {
  const [feedbackList, setFeedbackList] = useState<FeedbackItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState("");
  const [typeFilter, setTypeFilter] = useState("all");
  const [statusFilter, setStatusFilter] = useState("all");

  const [selectedFeedback, setSelectedFeedback] = useState<FeedbackItem | null>(null);
  const [updateStatusVal, setUpdateStatusVal] = useState<string>("Chờ xử lý");
  const [updating, setUpdating] = useState<boolean>(false);

  const fetchFeedback = useCallback(() => {
    setLoading(true);
    setError(null);
    apiFetch<{ items: FeedbackItem[] }>("/api/v1/admin/feedback")
      .then((res) => {
        const items = res.items || [];
        setFeedbackList(items);
        if (items.length > 0 && !selectedFeedback) {
          setSelectedFeedback(items[0]);
          setUpdateStatusVal(items[0].status);
        }
      })
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : "Không tải được danh sách phản hồi.";
        setError(message);
      })
      .finally(() => {
        setLoading(false);
      });
  }, [selectedFeedback]);

  useEffect(() => {
    queueMicrotask(() => {
      fetchFeedback();
    });
  }, [fetchFeedback]);

  const filteredFeedback = feedbackList.filter((f) => {
    const matchSearch =
      (f.userEmail || "").toLowerCase().includes(searchQuery.toLowerCase()) ||
      (f.userName || "").toLowerCase().includes(searchQuery.toLowerCase()) ||
      f.content.toLowerCase().includes(searchQuery.toLowerCase());
    const matchType = typeFilter === "all" || f.type.toLowerCase() === typeFilter.toLowerCase();
    const matchStatus = statusFilter === "all" || f.status === statusFilter;
    return matchSearch && matchType && matchStatus;
  });

  const handleUpdateStatus = async () => {
    if (!selectedFeedback) return;
    setUpdating(true);
    try {
      const updated = await apiFetch<FeedbackItem>(`/api/v1/admin/feedback/${selectedFeedback.feedbackId}/status`, {
        method: "PATCH",
        body: JSON.stringify({ status: updateStatusVal }),
      });
      setFeedbackList((prev) => prev.map((item) => (item.feedbackId === updated.feedbackId ? updated : item)));
      setSelectedFeedback(updated);
      alert("Cập nhật trạng thái phản hồi thành công!");
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Lỗi cập nhật trạng thái";
      alert(`Lỗi: ${message}`);
    } finally {
      setUpdating(false);
    }
  };

  return (
    <div className="page-content">
      <div className="page-heading">
        <div>
          <h2>Phản hồi người dùng</h2>
          <p>
            Tiếp nhận, theo dõi và cập nhật trạng thái xử lý phản hồi từ người dùng MMRA.
          </p>
        </div>
      </div>

      {error && (
        <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "12px 16px", borderRadius: "10px", marginBottom: "16px", fontSize: "14px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>{error}</span>
          <button className="primary-button" onClick={fetchFeedback} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      {/* Toolbar */}
      <section className="panel" style={{ marginBottom: "24px" }}>
        <div style={{ padding: "20px 24px", display: "flex", flexWrap: "wrap", gap: "12px", alignItems: "center" }}>
          <input
            type="search"
            className="search-input"
            placeholder="Tìm người gửi hoặc nội dung..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            style={{ flex: 1, minWidth: "260px" }}
          />

          <select
            value={typeFilter}
            onChange={(e) => setTypeFilter(e.target.value)}
            style={{ padding: "12px 16px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "13px", color: "#18332F" }}
          >
            <option value="all">Loại: Tất cả</option>
            <option value="Báo lỗi">Báo lỗi</option>
            <option value="Góp ý">Góp ý</option>
            <option value="Thuốc">Thuốc</option>
            <option value="Khác">Khác</option>
          </select>

          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            style={{ padding: "12px 16px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "13px", color: "#18332F" }}
          >
            <option value="all">Trạng thái: Tất cả</option>
            <option value="Chờ xử lý">Chờ xử lý</option>
            <option value="Đang xử lý">Đang xử lý</option>
            <option value="Đã xử lý">Đã xử lý</option>
          </select>

          <button
            type="button"
            className="primary-button"
            onClick={fetchFeedback}
            style={{ padding: "12px 20px" }}
          >
            Tìm kiếm
          </button>

          <button
            type="button"
            className="account-button"
            onClick={() => { setSearchQuery(""); setTypeFilter("all"); setStatusFilter("all"); }}
            style={{ padding: "12px 16px", background: "#FFFFFF", color: "#18332F", borderColor: "#DCE8E2", borderRadius: "10px" }}
          >
            Xóa lọc
          </button>
        </div>

        <div className="table-wrapper">
          <table>
            <thead>
              <tr>
                <th>Người gửi</th>
                <th>Loại phản hồi</th>
                <th>Nội dung</th>
                <th>Thời gian</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loading && feedbackList.length === 0 ? (
                <tr>
                  <td colSpan={6} style={{ textAlign: "center", padding: "32px", color: "#6B7280" }}>
                    Đang tải danh sách phản hồi...
                  </td>
                </tr>
              ) : filteredFeedback.length === 0 ? (
                <tr>
                  <td colSpan={6}>
                    <EmptyState
                      title="Không có phản hồi"
                      description="Hiện chưa có phản hồi nào từ người dùng hoặc không khớp bộ lọc."
                    />
                  </td>
                </tr>
              ) : (
                filteredFeedback.map((item) => {
                  const isSelected = selectedFeedback?.feedbackId === item.feedbackId;
                  return (
                    <tr key={item.feedbackId} style={{ background: isSelected ? "#F4F8F6" : "transparent" }}>
                      <td>
                        <strong>{item.userName || "Người dùng"}</strong>
                        <div style={{ fontSize: "12px", color: "#647A74" }}>{item.userEmail || item.userUid}</div>
                      </td>
                      <td>{item.type}</td>
                      <td style={{ maxWidth: "260px", whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>
                        {item.content}
                      </td>
                      <td style={{ color: "#647A74", fontSize: "12px" }}>
                        {new Date(item.createdAt).toLocaleString("vi-VN")}
                      </td>
                      <td>
                        <span
                          className="status-badge"
                          style={{
                            background: item.status === "Đã xử lý" ? "#E8F7F2" : item.status === "Đang xử lý" ? "#E0F2FE" : "#FEF3C7",
                            color: item.status === "Đã xử lý" ? "#0F6053" : item.status === "Đang xử lý" ? "#0369A1" : "#92400E",
                            border: item.status === "Đã xử lý" ? "1px solid #CCE6E0" : item.status === "Đang xử lý" ? "1px solid #BAE6FD" : "1px solid #FDE68A",
                          }}
                        >
                          {item.status}
                        </span>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="account-button"
                          onClick={() => { setSelectedFeedback(item); setUpdateStatusVal(item.status); }}
                          style={{ padding: "6px 14px", background: isSelected ? "#087F68" : "#FFFFFF", color: isSelected ? "#FFFFFF" : "#18332F", border: "1px solid #DCE8E2", borderRadius: "8px", fontSize: "12px" }}
                        >
                          {isSelected ? "Đang xem" : "Chi tiết"}
                        </button>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Detail panel matching Figma */}
      {selectedFeedback && (
        <section className="panel" style={{ padding: "28px" }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: "16px" }}>
            <div>
              <h3 style={{ fontSize: "18px", fontWeight: "700", color: "#18332F", marginBottom: "4px" }}>
                Chi tiết phản hồi · {selectedFeedback.feedbackId}
              </h3>
              <p style={{ color: "#647A74", fontSize: "13px", margin: 0 }}>
                Người gửi: {selectedFeedback.userName || "Người dùng"} · {selectedFeedback.userEmail || selectedFeedback.userUid} &nbsp;|&nbsp; {selectedFeedback.type} · {new Date(selectedFeedback.createdAt).toLocaleString("vi-VN")}
              </p>
            </div>
            <span
              className="status-badge"
              style={{
                background: selectedFeedback.status === "Đã xử lý" ? "#E8F7F2" : selectedFeedback.status === "Đang xử lý" ? "#E0F2FE" : "#FEF3C7",
                color: selectedFeedback.status === "Đã xử lý" ? "#0F6053" : selectedFeedback.status === "Đang xử lý" ? "#0369A1" : "#92400E",
              }}
            >
              {selectedFeedback.status}
            </span>
          </div>

          <div style={{ background: "#F4F8F6", padding: "20px", borderRadius: "12px", border: "1px solid #DCE8E2", fontSize: "14px", color: "#18332F", lineHeight: "1.6", marginBottom: "20px" }}>
            {selectedFeedback.content}
          </div>

          <div style={{ display: "flex", alignItems: "center", gap: "16px", paddingTop: "12px", borderTop: "1px solid #DCE8E2" }}>
            <span style={{ fontSize: "14px", fontWeight: "600", color: "#18332F" }}>Trạng thái xử lý</span>
            <select
              value={updateStatusVal}
              onChange={(e) => setUpdateStatusVal(e.target.value)}
              style={{ padding: "10px 16px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "13px", color: "#18332F" }}
            >
              <option value="Chờ xử lý">Chờ xử lý</option>
              <option value="Đang xử lý">Đang xử lý</option>
              <option value="Đã xử lý">Đã xử lý</option>
            </select>
            <button
              className="primary-button"
              onClick={handleUpdateStatus}
              disabled={updating}
              style={{ padding: "10px 20px" }}
            >
              {updating ? "Đang cập nhật..." : "Cập nhật trạng thái"}
            </button>
            <span style={{ fontSize: "12px", color: "#8EA39F", marginLeft: "auto" }}>
              {selectedFeedback.handledAt ? `Cập nhật gần nhất: ${new Date(selectedFeedback.handledAt).toLocaleString("vi-VN")}` : "Chưa cập nhật"}
            </span>
          </div>
        </section>
      )}
    </div>
  );
}
