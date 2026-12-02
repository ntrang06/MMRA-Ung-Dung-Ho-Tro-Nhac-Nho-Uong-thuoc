import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { UserListItem } from "../types";

export function UsersPage() {
  const [users, setUsers] = useState<UserListItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("all");
  const [roleFilter, setRoleFilter] = useState("all");

  const [confirmUser, setConfirmUser] = useState<UserListItem | null>(null);
  const [toggling, setToggling] = useState<boolean>(false);

  const [detailUser, setDetailUser] = useState<UserListItem | null>(null);
  const [loadingDetail, setLoadingDetail] = useState<boolean>(false);
  const [detailError, setDetailError] = useState<string | null>(null);

  const fetchUsers = useCallback((query = "", disabledParam?: boolean) => {
    setLoading(true);
    setError(null);
    let endpoint = "/api/v1/admin/users";
    const params = new URLSearchParams();
    if (query) params.set("search", query);
    if (disabledParam !== undefined) params.set("disabled", String(disabledParam));
    if (params.toString()) endpoint += `?${params.toString()}`;

    apiFetch<{ items: UserListItem[] }>(endpoint)
      .then((res) => {
        setUsers(res.items || []);
      })
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : "Không tải được danh sách người dùng.";
        setError(message);
      })
      .finally(() => {
        setLoading(false);
      });
  }, []);

  useEffect(() => {
    queueMicrotask(() => {
      fetchUsers("", undefined);
    });
  }, [fetchUsers]);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const disabledVal = statusFilter === "active" ? false : statusFilter === "inactive" ? true : undefined;
    fetchUsers(searchQuery, disabledVal);
  };

  const filteredUsers = users.filter((u) => {
    const matchRole =
      roleFilter === "all" ||
      (roleFilter === "admin" && u.isAdmin) ||
      (roleFilter === "user" && !u.isAdmin);
    return matchRole;
  });

  const totalCount = users.length;
  const activeCount = users.filter((u) => !u.disabled).length;
  const inactiveCount = users.filter((u) => u.disabled).length;

  const promptToggleUser = (user: UserListItem) => {
    setConfirmUser(user);
  };

  const executeToggleUser = async () => {
    if (!confirmUser) return;
    setToggling(true);
    try {
      const nextDisabled = !confirmUser.disabled;
      const updated = await apiFetch<UserListItem>(`/api/v1/admin/users/${confirmUser.uid}/status`, {
        method: "PATCH",
        body: JSON.stringify({ disabled: nextDisabled }),
      });
      setUsers((prev) => prev.map((u) => (u.uid === updated.uid ? updated : u)));
      setConfirmUser(null);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Không cập nhật được trạng thái người dùng.";
      alert(`Lỗi: ${message}`);
    } finally {
      setToggling(false);
    }
  };

  const handleOpenDetail = (u: UserListItem) => {
    setLoadingDetail(true);
    setDetailError(null);
    setDetailUser(u);
    apiFetch<UserListItem>(`/api/v1/admin/users/${u.uid}`)
      .then((res) => {
        setDetailUser(res);
      })
      .catch((err: unknown) => {
        console.error("Lỗi lấy chi tiết user", err);
        setDetailError(err instanceof Error ? err.message : "Khôn tải được chi tiết người dùng.");
      })
      .finally(() => {
        setLoadingDetail(false);
      });
  };

  const handleResetFilters = () => {
    setSearchQuery("");
    setStatusFilter("all");
    setRoleFilter("all");
    fetchUsers("", undefined);
  };

  return (
    <div className="page-content">
      <div className="page-heading">
        <div>
          <h2>Quản lý người dùng</h2>
          <p>
            Theo dõi thông tin người dùng thực tế từ Firebase Authentication và quản lý trạng thái Active / Inactive.
          </p>
        </div>
      </div>

      {error && (
        <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "12px 16px", borderRadius: "10px", marginBottom: "16px", fontSize: "14px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>{error}</span>
          <button className="primary-button" onClick={() => fetchUsers("", undefined)} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      {/* 3 KPI Cards */}
      <div className="stats-grid-3">
        <div className="stat-card">
          <div className="stat-card-top">
            <span>Tổng số người dùng</span>
            <span className="stat-card-icon">👥</span>
          </div>
          <strong>{loading && users.length === 0 ? "..." : totalCount}</strong>
          <small>Tài khoản Firebase Auth thực tế</small>
        </div>

        <div className="stat-card">
          <div className="stat-card-top">
            <span>Active</span>
            <span className="stat-card-icon">✓</span>
          </div>
          <strong>{loading && users.length === 0 ? "..." : activeCount}</strong>
          <small>Đang hoạt động</small>
        </div>

        <div className="stat-card">
          <div className="stat-card-top">
            <span>Inactive</span>
            <span className="stat-card-icon">⏸</span>
          </div>
          <strong>{loading && users.length === 0 ? "..." : inactiveCount}</strong>
          <small>Đã bị vô hiệu hóa (Disabled)</small>
        </div>
      </div>

      {/* Tìm kiếm và Bộ lọc */}
      <section className="panel" style={{ marginBottom: "24px" }}>
        <form onSubmit={handleSearchSubmit} style={{ padding: "20px 24px", display: "flex", flexWrap: "wrap", gap: "12px", alignItems: "center" }}>
          <input
            type="search"
            className="search-input"
            placeholder="Tìm theo UID, họ tên hoặc email..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            style={{ flex: 1, minWidth: "260px" }}
          />

          <button
            type="submit"
            className="primary-button"
            style={{ padding: "12px 20px" }}
          >
            Tìm kiếm
          </button>

          <select
            value={statusFilter}
            onChange={(e) => setStatusFilter(e.target.value)}
            style={{ padding: "12px 16px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "13px", color: "#18332F" }}
          >
            <option value="all">Trạng thái: Tất cả</option>
            <option value="active">Active</option>
            <option value="inactive">Inactive</option>
          </select>

          <select
            value={roleFilter}
            onChange={(e) => setRoleFilter(e.target.value)}
            style={{ padding: "12px 16px", borderRadius: "10px", border: "1px solid #DCE8E2", background: "#FFFFFF", fontSize: "13px", color: "#18332F" }}
          >
            <option value="all">Vai trò: Tất cả</option>
            <option value="user">Người dùng</option>
            <option value="admin">Admin</option>
          </select>

          <button
            type="button"
            className="account-button"
            onClick={handleResetFilters}
            style={{ padding: "12px 16px", background: "#FFFFFF", color: "#18332F", borderColor: "#DCE8E2", borderRadius: "10px" }}
          >
            Xóa lọc
          </button>
        </form>

        <div style={{ padding: "0 24px 14px", color: "#647A74", fontSize: "13px" }}>
          Kết quả: <strong>{filteredUsers.length}</strong> người dùng thực tế từ Firebase Auth
        </div>

        <div className="table-wrapper">
          <table>
            <thead>
              <tr>
                <th>UID</th>
                <th>Họ tên</th>
                <th>Email</th>
                <th>Vai trò</th>
                <th>Ngày tham gia</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loading && users.length === 0 ? (
                <tr>
                  <td colSpan={7} style={{ textAlign: "center", padding: "32px", color: "#6B7280" }}>
                    Đang tải danh sách người dùng...
                  </td>
                </tr>
              ) : filteredUsers.length === 0 ? (
                <tr>
                  <td colSpan={7}>
                    <EmptyState
                      title="Không tìm thấy người dùng"
                      description="Không có tài khoản nào phù hợp với từ khóa hoặc bộ lọc hiện tại."
                    />
                  </td>
                </tr>
              ) : (
                filteredUsers.map((u) => (
                  <tr key={u.uid}>
                    <td style={{ fontFamily: "monospace", fontSize: "12px", color: "#4B5563" }}>{u.uid}</td>
                    <td><strong>{u.displayName || "—"}</strong></td>
                    <td style={{ color: "#4B5563" }}>{u.email || "—"}</td>
                    <td>{u.isAdmin ? "Admin" : "Người dùng"}</td>
                    <td style={{ color: "#4B5563" }}>{u.createdAt ? new Date(u.createdAt).toLocaleDateString("vi-VN") : "—"}</td>
                    <td>
                      <span
                        className="status-badge"
                        style={{
                          background: !u.disabled ? "#E8F7F2" : "#FEF3C7",
                          color: !u.disabled ? "#0F6053" : "#92400E",
                          border: !u.disabled ? "1px solid #CCE6E0" : "1px solid #FDE68A",
                        }}
                      >
                        {!u.disabled ? "Active" : "Inactive"}
                      </span>
                    </td>
                    <td>
                      <div style={{ display: "flex", alignItems: "center", gap: "12px" }}>
                        <button
                          type="button"
                          className="account-button"
                          onClick={() => handleOpenDetail(u)}
                          style={{ padding: "6px 14px", background: "#FFFFFF", color: "#18332F", border: "1px solid #DCE8E2", borderRadius: "8px", fontSize: "12px" }}
                        >
                          Chi tiết
                        </button>
                        <label className="switch">
                          <input
                            type="checkbox"
                            checked={!u.disabled}
                            onChange={() => promptToggleUser(u)}
                            disabled={toggling}
                          />
                          <span className="slider round"></span>
                        </label>
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Confirmation Modal */}
      {confirmUser && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div style={{ background: "white", padding: "28px", borderRadius: "16px", width: "420px", maxWidth: "90%", textAlign: "center" }}>
            <h3 style={{ marginBottom: "12px", fontSize: "18px", fontWeight: "bold", color: "#18332F" }}>Xác nhận thay đổi trạng thái</h3>
            <p style={{ color: "#647A74", fontSize: "14px", marginBottom: "24px", lineHeight: "1.5" }}>
              Bạn có chắc muốn chuyển trạng thái tài khoản <strong>{confirmUser.email || confirmUser.uid}</strong> thành <strong>{!confirmUser.disabled ? "Inactive" : "Active"}</strong>?
            </p>
            <div style={{ display: "flex", justifyContent: "center", gap: "12px" }}>
              <button className="account-button" onClick={() => setConfirmUser(null)} style={{ background: "#FFFFFF", color: "#18332F", borderColor: "#DCE8E2", borderRadius: "10px" }}>Hủy</button>
              <button className="primary-button" onClick={executeToggleUser} disabled={toggling}>
                {toggling ? "Đang cập nhật..." : "Xác nhận"}
              </button>
            </div>
          </div>
        </div>
      )}

      {/* User Detail Modal */}
      {detailUser && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div style={{ background: "white", padding: "28px", borderRadius: "16px", width: "450px", maxWidth: "90%" }}>
            <h3 style={{ marginBottom: "16px", fontSize: "18px", fontWeight: "bold", color: "#18332F" }}>Chi tiết người dùng</h3>
            {loadingDetail ? (
              <div style={{ padding: "20px", textAlign: "center", color: "#6B7280" }}>Đang tải chi tiết...</div>
            ) : detailError ? (
              <div role="alert" style={{ padding: "16px", marginBottom: "24px", borderRadius: "10px", background: "#FEE2E2", color: "#DC2626", fontSize: "14px" }}>{detailError}</div>
            ) : (
              <div style={{ display: "flex", flexDirection: "column", gap: "10px", fontSize: "14px", color: "#374151", marginBottom: "24px" }}>
                <div><strong>UID:</strong> <span style={{ fontFamily: "monospace" }}>{detailUser.uid}</span></div>
                <div><strong>Họ tên:</strong> {detailUser.displayName || "—"}</div>
                <div><strong>Email:</strong> {detailUser.email || "—"}</div>
                <div><strong>Xác thực email:</strong> {detailUser.emailVerified ? "Đã xác thực" : "Chưa xác thực"}</div>
                <div><strong>Vai trò:</strong> {detailUser.isAdmin ? "Admin" : "Người dùng"}</div>
                <div><strong>Ngày tham gia:</strong> {detailUser.createdAt ? new Date(detailUser.createdAt).toLocaleString("vi-VN") : "—"}</div>
                <div><strong>Đăng nhập gần nhất:</strong> {detailUser.lastSignInAt ? new Date(detailUser.lastSignInAt).toLocaleString("vi-VN") : "—"}</div>
                <div><strong>Trạng thái:</strong> {!detailUser.disabled ? "Active" : "Inactive"}</div>
              </div>
            )}
            <div style={{ display: "flex", justifyContent: "flex-end" }}>
              <button className="primary-button" onClick={() => { setDetailUser(null); setDetailError(null); }}>Đóng</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
