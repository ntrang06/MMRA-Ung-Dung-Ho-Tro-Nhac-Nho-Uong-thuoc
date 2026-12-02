import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { NotificationItem } from "../types";

export function NotificationPage() {
  const [notifications, setNotifications] = useState<NotificationItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("all");

  const [showModal, setShowModal] = useState<boolean>(false);
  const [editingNotif, setEditingNotif] = useState<NotificationItem | null>(null);

  const [formTitle, setFormTitle] = useState("");
  const [formContent, setFormContent] = useState("");
  const [formAudience, setFormAudience] = useState("Tất cả người dùng");
  const [submitting, setSubmitting] = useState<boolean>(false);

  const fetchNotifications = useCallback(() => {
    setLoading(true);
    setError(null);
    apiFetch<{ items: NotificationItem[] }>("/api/v1/admin/notifications")
      .then((res) => {
        const items = res.items || [];
        setNotifications(items);
        if (items.length > 0 && !editingNotif) {
          setEditingNotif(items[0]);
          setFormTitle(items[0].title);
          setFormContent(items[0].content);
          setFormAudience(items[0].targetAudience);
        }
      })
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : "Không tải được danh sách thông báo.";
        setError(message);
      })
      .finally(() => {
        setLoading(false);
      });
  }, [editingNotif]);

  useEffect(() => {
    queueMicrotask(() => {
      fetchNotifications();
    });
  }, [fetchNotifications]);

  const filteredNotifications = notifications.filter((n) => {
    const matchSearch =
      n.title.toLowerCase().includes(searchQuery.toLowerCase()) ||
      n.content.toLowerCase().includes(searchQuery.toLowerCase());
    const matchStatus = statusFilter === "all" || n.status.toLowerCase() === statusFilter.toLowerCase();
    return matchSearch && matchStatus;
  });

  const handleCreateNew = () => {
    setEditingNotif(null);
    setFormTitle("");
    setFormContent("");
    setFormAudience("Tất cả người dùng");
    setShowModal(true);
  };

  const handleOpenEdit = (n: NotificationItem) => {
    setEditingNotif(n);
    setFormTitle(n.title);
    setFormContent(n.content);
    setFormAudience(n.targetAudience);
    setShowModal(true);
  };

  const handleSaveDraft = async (e: React.FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    try {
      if (editingNotif) {
        await apiFetch(`/api/v1/admin/notifications/${editingNotif.notificationId}`, {
          method: "PUT",
          body: JSON.stringify({
            title: formTitle,
            content: formContent,
            targetAudience: formAudience,
          }),
        });
      } else {
        await apiFetch("/api/v1/admin/notifications", {
          method: "POST",
          body: JSON.stringify({
            title: formTitle,
            content: formContent,
            targetAudience: formAudience,
          }),
        });
      }
      setShowModal(false);
      fetchNotifications();
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Không lưu được thông báo.";
      alert(`Lỗi: ${message}`);
    } finally {
      setSubmitting(false);
    }
  };

  const handleSendNotification = async (notifId?: string) => {
    const targetId = notifId || editingNotif?.notificationId;
    if (!targetId) return;

    if (!window.confirm("Bạn có chắc chắn muốn gửi thông báo này đến người dùng?")) return;

    try {
      const updated = await apiFetch<NotificationItem>(`/api/v1/admin/notifications/${targetId}/send`, {
        method: "POST",
      });
      setNotifications((prev) => prev.map((item) => (item.notificationId === updated.notificationId ? updated : item)));
      if (editingNotif && editingNotif.notificationId === targetId) {
        setEditingNotif(updated);
      }
      alert("Gửi thông báo thành công!");
      fetchNotifications();
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Không gửi được thông báo.";
      alert(`Lỗi gửi: ${message}`);
    }
  };

  return (
    <div className="page-content">
      <div className="page-heading">
        <div>
          <h2>Thông báo hệ thống</h2>
          <p>
            Quản lý nội dung, đối tượng nhận và trạng thái gửi thông báo MMRA.
          </p>
        </div>

        <button className="primary-button" onClick={handleCreateNew}>
          + Tạo thông báo
        </button>
      </div>

      {error && (
        <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "12px 16px", borderRadius: "10px", marginBottom: "16px", fontSize: "14px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>{error}</span>
          <button className="primary-button" onClick={fetchNotifications} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      {/* Toolbar */}
      <section className="panel" style={{ marginBottom: "24px" }}>
        <div style={{ padding: "20px 24px", display: "flex", flexWrap: "wrap", gap: "12px", alignItems: "center" }}>
          <input
            type="search"
            className="search-input"
            placeholder="Tìm tiêu đề hoặc nội dung thông báo..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            style={{ flex: 1, minWidth: "260px" }}
          />

          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            style={{ padding: "12px 16px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "13px", color: "#18332F" }}
          >
            <option value="all">Trạng thái: Tất cả</option>
            <option value="Đã gửi">Đã gửi</option>
            <option value="Bản nháp">Bản nháp</option>
            <option value="Gửi lỗi">Gửi lỗi</option>
          </select>

          <button
            type="button"
            className="primary-button"
            onClick={fetchNotifications}
            style={{ padding: "12px 20px" }}
          >
            Tìm kiếm
          </button>

          <button
            type="button"
            className="account-button"
            onClick={() => { setSearchQuery(""); setStatusFilter("all"); }}
            style={{ padding: "12px 16px", background: "#FFFFFF", color: "#18332F", borderColor: "#DCE8E2", borderRadius: "10px" }}
          >
            Xóa lọc
          </button>
        </div>

        <div className="table-wrapper">
          <table>
            <thead>
              <tr>
                <th>Tiêu đề</th>
                <th>Nội dung</th>
                <th>Đối tượng nhận</th>
                <th>Thời gian gửi</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loading && notifications.length === 0 ? (
                <tr>
                  <td colSpan={6} style={{ textAlign: "center", padding: "32px", color: "#6B7280" }}>
                    Đang tải danh sách thông báo...
                  </td>
                </tr>
              ) : filteredNotifications.length === 0 ? (
                <tr>
                  <td colSpan={6}>
                    <EmptyState
                      title="Không có thông báo"
                      description="Chưa có thông báo hệ thống nào được tạo hoặc không khớp bộ lọc."
                    />
                  </td>
                </tr>
              ) : (
                filteredNotifications.map((item) => {
                  const isSelected = editingNotif?.notificationId === item.notificationId;
                  return (
                    <tr key={item.notificationId} style={{ background: isSelected ? "#F4F8F6" : "transparent" }}>
                      <td><strong>{item.title}</strong></td>
                      <td style={{ maxWidth: "260px", whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>
                        {item.content}
                      </td>
                      <td>{item.targetAudience}</td>
                      <td style={{ color: "#647A74", fontSize: "12px" }}>
                        {item.sentAt ? new Date(item.sentAt).toLocaleString("vi-VN") : "Chưa gửi"}
                      </td>
                      <td>
                        <span
                          className="status-badge"
                          style={{
                            background: item.status === "Đã gửi" ? "#E8F7F2" : item.status === "Gửi lỗi" ? "#FEE2E2" : "#FEF3C7",
                            color: item.status === "Đã gửi" ? "#0F6053" : item.status === "Gửi lỗi" ? "#DC2626" : "#92400E",
                            border: item.status === "Đã gửi" ? "1px solid #CCE6E0" : item.status === "Gửi lỗi" ? "1px solid #FCA5A5" : "1px solid #FDE68A",
                          }}
                        >
                          {item.status}
                        </span>
                      </td>
                      <td>
                        <div style={{ display: "flex", gap: "8px" }}>
                          <button
                            type="button"
                            className="account-button"
                            onClick={() => handleOpenEdit(item)}
                            style={{ padding: "6px 12px", background: "#FFFFFF", color: "#18332F", border: "1px solid #DCE8E2", borderRadius: "8px", fontSize: "12px" }}
                          >
                            {isSelected ? "Đang sửa" : "Chi tiết"}
                          </button>
                          {item.status !== "Đã gửi" && (
                            <button
                              type="button"
                              className="primary-button"
                              onClick={() => handleSendNotification(item.notificationId)}
                              style={{ padding: "6px 12px", fontSize: "12px" }}
                            >
                              Gửi
                            </button>
                          )}
                        </div>
                      </td>
                    </tr>
                  );
                })
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Edit / Create Form Panel matching Figma */}
      {editingNotif && (
        <section className="panel" style={{ padding: "28px" }}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "flex-start", marginBottom: "20px" }}>
            <h3 style={{ fontSize: "18px", fontWeight: "700", color: "#18332F", margin: 0 }}>
              Chỉnh sửa thông báo · {editingNotif.notificationId}
            </h3>
            <span
              className="status-badge"
              style={{
                background: editingNotif.status === "Đã gửi" ? "#E8F7F2" : "#FEF3C7",
                color: editingNotif.status === "Đã gửi" ? "#0F6053" : "#92400E",
              }}
            >
              {editingNotif.status}
            </span>
          </div>

          <form onSubmit={handleSaveDraft} style={{ display: "flex", flexDirection: "column", gap: "16px" }}>
            <div style={{ display: "grid", gridTemplateColumns: "2fr 1fr", gap: "16px" }}>
              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "6px", color: "#18332F" }}>Tiêu đề *</label>
                <input
                  type="text"
                  value={formTitle}
                  onChange={(e) => setFormTitle(e.target.value)}
                  required
                  style={{ width: "100%", padding: "12px 14px", borderRadius: "10px", border: "1px solid #DCE8E2", fontSize: "14px" }}
                />
              </div>
              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "6px", color: "#18332F" }}>Đối tượng nhận *</label>
                <select
                  value={formAudience}
                  onChange={(e) => setFormAudience(e.target.value)}
                  style={{ width: "100%", padding: "12px 14px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "14px", color: "#18332F" }}
                >
                  <option value="Tất cả người dùng">Tất cả người dùng</option>
                  <option value="Người dùng mới">Người dùng mới</option>
                  <option value="Người dùng Android">Người dùng Android</option>
                </select>
              </div>
            </div>

            <div>
              <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "6px", color: "#18332F" }}>Nội dung *</label>
              <textarea
                value={formContent}
                onChange={(e) => setFormContent(e.target.value)}
                required
                rows={4}
                style={{ width: "100%", padding: "12px 14px", borderRadius: "10px", border: "1px solid #DCE8E2", fontSize: "14px", fontFamily: "inherit" }}
              />
            </div>

            <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", paddingTop: "12px", borderTop: "1px solid #DCE8E2" }}>
              <span style={{ fontSize: "12px", color: "#647A74" }}>
                Thông báo sẽ gửi đến tất cả người dùng khi chọn &ldquo;Gửi thông báo&rdquo;.
              </span>
              <div style={{ display: "flex", gap: "12px" }}>
                <button
                  type="submit"
                  className="account-button"
                  disabled={submitting}
                  style={{ padding: "12px 20px", background: "#FFFFFF", color: "#18332F", borderColor: "#DCE8E2", borderRadius: "10px" }}
                >
                  {submitting ? "Đang lưu..." : "Lưu thay đổi"}
                </button>
                <button
                  type="button"
                  className="primary-button"
                  onClick={() => handleSendNotification()}
                  style={{ padding: "12px 24px" }}
                >
                  Gửi thông báo
                </button>
              </div>
            </div>
          </form>
        </section>
      )}

      {showModal && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div style={{ background: "white", padding: "28px", borderRadius: "16px", width: "500px", maxWidth: "90%" }}>
            <h3 style={{ marginBottom: "16px", fontSize: "18px", fontWeight: "bold", color: "#18332F" }}>
              Tạo thông báo hệ thống mới
            </h3>

            <form onSubmit={handleSaveDraft} style={{ display: "flex", flexDirection: "column", gap: "14px" }}>
              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Tiêu đề *</label>
                <input
                  type="text"
                  value={formTitle}
                  onChange={(e) => setFormTitle(e.target.value)}
                  required
                  placeholder="Nhập tiêu đề thông báo..."
                  style={{ width: "100%", padding: "10px 14px", borderRadius: "8px", border: "1px solid #DCE8E2" }}
                />
              </div>

              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Đối tượng nhận *</label>
                <select
                  value={formAudience}
                  onChange={(e) => setFormAudience(e.target.value)}
                  style={{ width: "100%", padding: "10px 14px", borderRadius: "8px", border: "1px solid #DCE8E2", background: "#FFFFFF" }}
                >
                  <option value="Tất cả người dùng">Tất cả người dùng</option>
                  <option value="Người dùng mới">Người dùng mới</option>
                  <option value="Người dùng Android">Người dùng Android</option>
                </select>
              </div>

              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Nội dung *</label>
                <textarea
                  value={formContent}
                  onChange={(e) => setFormContent(e.target.value)}
                  required
                  rows={4}
                  placeholder="Nhập nội dung thông báo hệ thống..."
                  style={{ width: "100%", padding: "10px 14px", borderRadius: "8px", border: "1px solid #DCE8E2", fontFamily: "inherit" }}
                />
              </div>

              <div style={{ display: "flex", justifyContent: "flex-end", gap: "10px", marginTop: "16px" }}>
                <button
                  type="button"
                  className="account-button"
                  onClick={() => setShowModal(false)}
                  style={{ padding: "10px 16px", background: "#E5E7EB", border: "none", borderRadius: "8px" }}
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  className="primary-button"
                  disabled={submitting}
                  style={{ padding: "10px 20px" }}
                >
                  {submitting ? "Đang lưu..." : "Lưu bản nháp"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}
