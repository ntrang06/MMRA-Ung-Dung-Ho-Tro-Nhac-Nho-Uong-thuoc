import { useState, useEffect, useCallback } from "react";
import { auth, googleProvider } from "./firebase/config";
import { signInWithPopup, signInWithEmailAndPassword, signOut, onAuthStateChanged } from "firebase/auth";
import { apiFetch } from "./api/client";
import "./App.css";

type Page = "dashboard" | "medicines" | "audit" | "users";

type MenuItem = {
  id: Page;
  label: string;
  icon: string;
};

const menuItems: MenuItem[] = [
  { id: "dashboard", label: "Tổng quan", icon: "▦" },
  { id: "medicines", label: "Danh mục thuốc", icon: "▤" },
  { id: "audit", label: "Nhật ký quản trị", icon: "◷" },
  { id: "users", label: "Quản lý người dùng", icon: "👤" },
];

const pageTitles: Record<Page, string> = {
  dashboard: "Tổng quan hệ thống",
  medicines: "Quản lý danh mục thuốc",
  audit: "Nhật ký quản trị",
  users: "Quản lý người dùng",
};

interface AdminSummary {
  totalMedicines: number;
  activeMedicines: number;
  inactiveMedicines: number;
  totalAuditLogs: number;
  apiStatus: string;
}

interface CatalogMedicine {
  catalogId: string;
  name: string;
  strength: string;
  dosageForm: string;
  source: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
  updatedByUid: string;
}

interface AuditLogItem {
  logId: string;
  actorUid: string;
  action: string;
  resourceType: string;
  resourceId: string;
  createdAt: string;
}

interface UserListItem {
  uid: string;
  email: string | null;
  displayName: string | null;
  disabled: boolean;
  emailVerified: boolean;
  createdAt: string | null;
  lastSignInAt: string | null;
  isAdmin: boolean;
}

function EmptyState({
  title,
  description,
}: {
  title: string;
  description: string;
}) {
  return (
    <div className="empty-state">
      <div className="empty-icon">▤</div>
      <h3>{title}</h3>
      <p>{description}</p>
    </div>
  );
}

function DashboardPage() {
  const [summary, setSummary] = useState<AdminSummary | null>(null);
  const [loadingSummary, setLoadingSummary] = useState<boolean>(true);
  const [summaryError, setSummaryError] = useState<string | null>(null);

  const [recentLogs, setRecentLogs] = useState<AuditLogItem[]>([]);
  const [loadingLogs, setLoadingLogs] = useState<boolean>(true);

  const fetchDashboardData = useCallback((showLoading = true) => {
    if (showLoading) {
      setLoadingSummary(true);
      setLoadingLogs(true);
    }
    setSummaryError(null);

    apiFetch<AdminSummary>("/api/v1/admin/summary")
      .then((res) => {
        setSummary(res);
      })
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : "Không tải được thống kê hệ thống.";
        setSummaryError(message);
      })
      .finally(() => {
        setLoadingSummary(false);
      });

    apiFetch<{ items: AuditLogItem[] }>("/api/v1/admin/audit-logs?limit=5")
      .then((res) => {
        setRecentLogs(res.items || []);
      })
      .catch((err: unknown) => {
        console.error("Lỗi tải nhật ký gần đây", err);
      })
      .finally(() => {
        setLoadingLogs(false);
      });
  }, []);

  useEffect(() => {
    queueMicrotask(() => {
      fetchDashboardData(true);
    });
  }, [fetchDashboardData]);

  return (
    <div className="page-content">
      <div className="page-heading">
        <div>
          <h2>Tổng quan hệ thống</h2>
          <p>
            Theo dõi danh mục thuốc dùng chung và hoạt động quản trị của MMRA.
          </p>
        </div>
        <button className="primary-button" onClick={() => fetchDashboardData(true)} disabled={loadingSummary}>
          {loadingSummary ? "Đang làm mới..." : "Làm mới số liệu"}
        </button>
      </div>

      {summaryError && (
        <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "12px 16px", borderRadius: "10px", marginBottom: "16px", fontSize: "14px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>{summaryError}</span>
          <button className="primary-button" onClick={() => fetchDashboardData(true)} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      <div className="stats-grid">
        <div className="stat-card">
          <div className="stat-card-top">
            <span>Tổng số thuốc trong danh mục</span>
            <span className="stat-card-icon">💊</span>
          </div>
          <strong>{loadingSummary && !summary ? "..." : summary?.totalMedicines ?? 0}</strong>
          <small>Danh mục dùng chung toàn hệ thống</small>
        </div>

        <div className="stat-card">
          <div className="stat-card-top">
            <span>Thuốc đang hoạt động</span>
            <span className="stat-card-icon">✓</span>
          </div>
          <strong>{loadingSummary && !summary ? "..." : summary?.activeMedicines ?? 0}</strong>
          <small>Đang hiển thị trên hệ thống</small>
        </div>

        <div className="stat-card">
          <div className="stat-card-top">
            <span>Tổng số nhật ký quản trị</span>
            <span className="stat-card-icon">🕒</span>
          </div>
          <strong>{loadingSummary && !summary ? "..." : summary?.totalAuditLogs ?? 0}</strong>
          <small>Ghi nhận thao tác Admin</small>
        </div>

        <div className="stat-card health-card">
          <div className="stat-card-top">
            <span>Trạng thái API Backend</span>
            <span className="stat-card-icon">⚡</span>
          </div>
          <strong>{loadingSummary && !summary ? "..." : summary?.apiStatus === "healthy" ? "Khỏe mạnh (Healthy)" : summary?.apiStatus || "Ổn định"}</strong>
          <small>FastAPI Admin API</small>
        </div>
      </div>

      <section className="panel">
        <div className="panel-header">
          <h3>Hoạt động quản trị gần đây</h3>
          <span className="muted">Admin Audit Logs</span>
        </div>

        {loadingLogs && recentLogs.length === 0 ? (
          <div style={{ padding: "24px", textAlign: "center", color: "#6B7280" }}>Đang tải nhật ký...</div>
        ) : recentLogs.length === 0 ? (
          <EmptyState
            title="Chưa có nhật ký hiển thị"
            description="Các thao tác thêm, sửa, xóa thuốc của Admin sẽ được ghi nhận tại đây."
          />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr>
                  <th>Hành động</th>
                  <th>Loại tài nguyên</th>
                  <th>Mã tài nguyên</th>
                  <th>Quản trị viên (UID)</th>
                  <th>Thời gian</th>
                </tr>
              </thead>
              <tbody>
                {recentLogs.map((log) => (
                  <tr key={log.logId}>
                    <td>
                      <span className="status-badge" style={{ background: "#E8F7F2", color: "#0F6053" }}>
                        {log.action}
                      </span>
                    </td>
                    <td>{log.resourceType}</td>
                    <td style={{ fontFamily: "monospace", fontSize: "12px", color: "#4B5563" }}>{log.resourceId}</td>
                    <td style={{ fontFamily: "monospace", fontSize: "12px", color: "#4B5563" }}>{log.actorUid.substring(0, 10)}...</td>
                    <td style={{ color: "#4B5563" }}>{new Date(log.createdAt).toLocaleString("vi-VN")}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

function MedicinesPage() {
  const [medicines, setMedicines] = useState<CatalogMedicine[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState<string>("");

  const [showAddModal, setShowAddModal] = useState<boolean>(false);
  const [editingMedicine, setEditingMedicine] = useState<CatalogMedicine | null>(null);

  const [formName, setFormName] = useState<string>("");
  const [formStrength, setFormStrength] = useState<string>("");
  const [formDosageForm, setFormDosageForm] = useState<string>("");
  const [formSource, setFormSource] = useState<string>("admin");
  const [formActive, setFormActive] = useState<boolean>(true);
  const [formSubmitting, setFormSubmitting] = useState<boolean>(false);
  const [formError, setFormError] = useState<string | null>(null);

  const fetchMedicines = useCallback((query = "", showLoading = true) => {
    if (showLoading) {
      setLoading(true);
    }
    setError(null);
    const endpoint = query ? `/api/v1/admin/medicines?search=${encodeURIComponent(query)}` : "/api/v1/admin/medicines";

    apiFetch<{ items: CatalogMedicine[] }>(endpoint)
      .then((res) => {
        setMedicines(res.items || []);
      })
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : "Không tải được danh mục thuốc.";
        setError(message);
      })
      .finally(() => {
        setLoading(false);
      });
  }, []);

  useEffect(() => {
    queueMicrotask(() => {
      fetchMedicines("", true);
    });
  }, [fetchMedicines]);

  const handleSearchSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    fetchMedicines(searchQuery, true);
  };

  const openAddModal = () => {
    setEditingMedicine(null);
    setFormName("");
    setFormStrength("");
    setFormDosageForm("");
    setFormSource("admin");
    setFormActive(true);
    setFormError(null);
    setShowAddModal(true);
  };

  const openEditModal = (med: CatalogMedicine) => {
    setEditingMedicine(med);
    setFormName(med.name);
    setFormStrength(med.strength);
    setFormDosageForm(med.dosageForm);
    setFormSource(med.source);
    setFormActive(med.active);
    setFormError(null);
    setShowAddModal(true);
  };

  const handleSaveMedicine = async (e: React.FormEvent) => {
    e.preventDefault();
    setFormSubmitting(true);
    setFormError(null);

    try {
      if (editingMedicine) {
        await apiFetch(`/api/v1/admin/medicines/${editingMedicine.catalogId}`, {
          method: "PUT",
          body: JSON.stringify({
            name: formName,
            strength: formStrength,
            dosageForm: formDosageForm,
            source: formSource,
            active: formActive,
          }),
        });
      } else {
        await apiFetch("/api/v1/admin/medicines", {
          method: "POST",
          body: JSON.stringify({
            name: formName,
            strength: formStrength,
            dosageForm: formDosageForm,
            source: formSource,
          }),
        });
      }
      setShowAddModal(false);
      fetchMedicines(searchQuery, true);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Không lưu được thông tin thuốc.";
      setFormError(message);
    } finally {
      setFormSubmitting(false);
    }
  };

  const handleDeleteMedicine = async (catalogId: string) => {
    if (!window.confirm("Bạn có chắc chắn muốn ẩn/xóa mềm thuốc này khỏi danh mục chung?")) return;

    try {
      await apiFetch(`/api/v1/admin/medicines/${catalogId}`, {
        method: "DELETE",
      });
      fetchMedicines(searchQuery, true);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Lỗi không xác định";
      alert(`Lỗi khi ẩn thuốc: ${message}`);
    }
  };

  return (
    <div className="page-content">
      <div className="page-heading">
        <div>
          <h2>Danh mục thuốc dùng chung</h2>
          <p>
            Quản lý danh mục thuốc chuẩn hóa toàn hệ thống (Admin Catalog).
          </p>
        </div>

        <button className="primary-button" onClick={openAddModal}>
          + Thêm thuốc mới
        </button>
      </div>

      {error && (
        <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "12px 16px", borderRadius: "10px", marginBottom: "16px", fontSize: "14px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>{error}</span>
          <button className="primary-button" onClick={() => fetchMedicines(searchQuery, true)} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      <section className="panel">
        <form onSubmit={handleSearchSubmit} className="table-toolbar">
          <input
            type="search"
            className="search-input"
            placeholder="Tìm kiếm tên thuốc, hàm lượng, dạng..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            aria-label="Tìm kiếm thuốc"
          />
          <button type="submit" className="primary-button" style={{ padding: "12px 20px" }}>
            Tìm kiếm
          </button>
        </form>

        <div className="table-wrapper">
          <table>
            <thead>
              <tr>
                <th>Tên thuốc</th>
                <th>Hàm lượng</th>
                <th>Dạng bào chế</th>
                <th>Nguồn</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loading && medicines.length === 0 ? (
                <tr>
                  <td colSpan={6} style={{ textAlign: "center", padding: "32px", color: "#6B7280" }}>
                    Đang tải danh mục thuốc...
                  </td>
                </tr>
              ) : medicines.length === 0 ? (
                <tr>
                  <td colSpan={6}>
                    <EmptyState
                      title="Không tìm thấy thuốc"
                      description="Danh mục thuốc dùng chung hiện chưa có dữ liệu hoặc không khớp từ khóa tìm kiếm."
                    />
                  </td>
                </tr>
              ) : (
                medicines.map((med) => (
                  <tr key={med.catalogId}>
                    <td><strong>{med.name}</strong></td>
                    <td>{med.strength || "—"}</td>
                    <td>{med.dosageForm || "—"}</td>
                    <td><span className="muted">{med.source}</span></td>
                    <td>
                      <span className="status-badge" style={{ background: med.active ? "#E8F7F2" : "#FEF3C7", color: med.active ? "#0F6053" : "#92400E", border: med.active ? "1px solid #CCE6E0" : "1px solid #FDE68A" }}>
                        {med.active ? "Hoạt động" : "Tạm ẩn"}
                      </span>
                    </td>
                    <td>
                      <div style={{ display: "flex", gap: "8px" }}>
                        <button
                          type="button"
                          className="account-button"
                          onClick={() => openEditModal(med)}
                          style={{ padding: "6px 14px", background: "#FFFFFF", color: "#18332F", border: "1px solid #DCE8E2", borderRadius: "8px" }}
                        >
                          Sửa
                        </button>
                        <button
                          type="button"
                          className="account-button"
                          onClick={() => handleDeleteMedicine(med.catalogId)}
                          style={{ padding: "6px 14px", background: "#FEF2F2", color: "#DC2626", border: "1px solid #FCA5A5", borderRadius: "8px" }}
                        >
                          Ẩn
                        </button>
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>

      {showAddModal && (
        <div style={{ position: "fixed", inset: 0, background: "rgba(0,0,0,0.5)", display: "flex", alignItems: "center", justifyContent: "center", zIndex: 1000 }}>
          <div style={{ background: "white", padding: "24px", borderRadius: "16px", width: "450px", maxWidth: "90%" }}>
            <h3 style={{ marginBottom: "16px", fontSize: "18px", fontWeight: "bold" }}>
              {editingMedicine ? "Cập nhật thuốc trong danh mục" : "Thêm thuốc vào danh mục chung"}
            </h3>

            {formError && (
              <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "10px", borderRadius: "8px", fontSize: "13px", marginBottom: "14px" }}>
                {formError}
              </div>
            )}

            <form onSubmit={handleSaveMedicine} style={{ display: "flex", flexDirection: "column", gap: "12px" }}>
              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Tên thuốc *</label>
                <input
                  type="text"
                  value={formName}
                  onChange={(e) => setFormName(e.target.value)}
                  required
                  placeholder="Ví dụ: Paracetamol"
                  style={{ width: "100%", padding: "10px", borderRadius: "8px", border: "1px solid #D1D5DB" }}
                />
              </div>

              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Hàm lượng</label>
                <input
                  type="text"
                  value={formStrength}
                  onChange={(e) => setFormStrength(e.target.value)}
                  placeholder="Ví dụ: 500 mg"
                  style={{ width: "100%", padding: "10px", borderRadius: "8px", border: "1px solid #D1D5DB" }}
                />
              </div>

              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Dạng bào chế</label>
                <input
                  type="text"
                  value={formDosageForm}
                  onChange={(e) => setFormDosageForm(e.target.value)}
                  placeholder="Ví dụ: Viên nén"
                  style={{ width: "100%", padding: "10px", borderRadius: "8px", border: "1px solid #D1D5DB" }}
                />
              </div>

              <div>
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Nguồn dữ liệu</label>
                <input
                  type="text"
                  value={formSource}
                  onChange={(e) => setFormSource(e.target.value)}
                  placeholder="admin"
                  style={{ width: "100%", padding: "10px", borderRadius: "8px", border: "1px solid #D1D5DB" }}
                />
              </div>

              {editingMedicine && (
                <div style={{ display: "flex", alignItems: "center", gap: "8px", marginTop: "4px" }}>
                  <input
                    type="checkbox"
                    id="activeCheck"
                    checked={formActive}
                    onChange={(e) => setFormActive(e.target.checked)}
                  />
                  <label htmlFor="activeCheck" style={{ fontSize: "14px", fontWeight: 500 }}>Đang hoạt động</label>
                </div>
              )}

              <div style={{ display: "flex", justifyContent: "flex-end", gap: "10px", marginTop: "16px" }}>
                <button
                  type="button"
                  className="account-button"
                  onClick={() => setShowAddModal(false)}
                  style={{ padding: "10px 16px", background: "#E5E7EB", border: "none" }}
                >
                  Hủy
                </button>
                <button
                  type="submit"
                  className="primary-button"
                  disabled={formSubmitting}
                  style={{ padding: "10px 20px" }}
                >
                  {formSubmitting ? "Đang lưu..." : "Lưu thuốc"}
                </button>
              </div>
            </form>
          </div>
        </div>
      )}
    </div>
  );
}

function AuditLogsPage() {
  const [logs, setLogs] = useState<AuditLogItem[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);

  const fetchLogs = useCallback(() => {
    setLoading(true);
    setError(null);
    apiFetch<{ items: AuditLogItem[] }>("/api/v1/admin/audit-logs?limit=50")
      .then((res) => {
        setLogs(res.items || []);
      })
      .catch((err: unknown) => {
        const message = err instanceof Error ? err.message : "Không tải được nhật ký quản trị.";
        setError(message);
      })
      .finally(() => {
        setLoading(false);
      });
  }, []);

  useEffect(() => {
    queueMicrotask(() => {
      fetchLogs();
    });
  }, [fetchLogs]);

  return (
    <div className="page-content">
      <div className="page-heading">
        <div>
          <h2>Nhật ký quản trị</h2>
          <p>
            Theo dõi lịch sử thao tác của các quản trị viên trên hệ thống.
          </p>
        </div>
      </div>

      {error && (
        <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "12px 16px", borderRadius: "10px", marginBottom: "16px", fontSize: "14px", display: "flex", justifyContent: "space-between", alignItems: "center" }}>
          <span>{error}</span>
          <button className="primary-button" onClick={() => fetchLogs()} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      <section className="panel">
        {loading && logs.length === 0 ? (
          <div style={{ padding: "32px", textAlign: "center", color: "#6B7280" }}>Đang tải nhật ký quản trị...</div>
        ) : logs.length === 0 ? (
          <EmptyState
            title="Chưa có nhật ký ghi nhận"
            description="Mọi thao tác thay đổi danh mục thuốc sẽ được ghi lại tại đây."
          />
        ) : (
          <div className="table-wrapper">
            <table>
              <thead>
                <tr>
                  <th>Hành động</th>
                  <th>Loại tài nguyên</th>
                  <th>ID tài nguyên</th>
                  <th>Admin UID</th>
                  <th>Thời gian</th>
                </tr>
              </thead>
              <tbody>
                {logs.map((log) => (
                  <tr key={log.logId}>
                    <td>
                      <span className="status-badge" style={{ background: "#E8F7F2", color: "#0F6053" }}>
                        {log.action}
                      </span>
                    </td>
                    <td>{log.resourceType}</td>
                    <td style={{ fontFamily: "monospace", fontSize: "12px", color: "#4B5563" }}>{log.resourceId}</td>
                    <td style={{ fontFamily: "monospace", fontSize: "12px", color: "#4B5563" }}>{log.actorUid.substring(0, 10)}...</td>
                    <td style={{ color: "#4B5563" }}>{new Date(log.createdAt).toLocaleString("vi-VN")}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}

function UsersPage() {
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
    setDetailUser(u);
    apiFetch<UserListItem>(`/api/v1/admin/users/${u.uid}`)
      .then((res) => {
        setDetailUser(res);
      })
      .catch((err: unknown) => {
        console.error("Lỗi lấy chi tiết user", err);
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
              <button className="primary-button" onClick={() => setDetailUser(null)}>Đóng</button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}

function LoginPage({
  onGoogleLogin,
  onEmailLogin,
  loading,
  error,
}: {
  onGoogleLogin: () => void;
  onEmailLogin: (e: React.FormEvent<HTMLFormElement>) => void;
  loading: boolean;
  error: string | null;
}) {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");

  return (
    <div className="login-screen">
      <div className="login-card">
        <div className="login-logo">M</div>

        <h1>MMRA Admin</h1>

        <p>
          Hệ thống quản trị ứng dụng hỗ trợ
          quản lý và nhắc nhở uống thuốc.
        </p>

        {error && (
          <div style={{ background: "#FEE2E2", color: "#DC2626", padding: "10px", borderRadius: "8px", fontSize: "13px", marginBottom: "16px" }}>
            {error}
          </div>
        )}

        <button
          type="button"
          className="primary-button login-button"
          onClick={onGoogleLogin}
          disabled={loading}
          style={{ marginBottom: "16px" }}
        >
          {loading ? "Đang xử lý..." : "Đăng nhập với Google"}
        </button>

        <div style={{ textAlign: "center", margin: "12px 0", color: "#6B7280", fontSize: "13px" }}>
          hoặc đăng nhập bằng email
        </div>

        <form onSubmit={onEmailLogin} style={{ display: "flex", flexDirection: "column", gap: "12px" }}>
          <input
            type="email"
            placeholder="Email quản trị"
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            required
            style={{ padding: "10px 14px", borderRadius: "8px", border: "1px solid #D1D5DB", fontSize: "14px" }}
          />
          <input
            type="password"
            placeholder="Mật khẩu"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            required
            style={{ padding: "10px 14px", borderRadius: "8px", border: "1px solid #D1D5DB", fontSize: "14px" }}
          />
          <button
            type="submit"
            className="primary-button"
            disabled={loading}
            style={{ marginTop: "4px" }}
          >
            {loading ? "Đang đăng nhập..." : "Đăng nhập"}
          </button>
        </form>

        <p className="login-hint" style={{ marginTop: "16px" }}>
          Yêu cầu tài khoản được cấp quyền Admin trên Firebase & FastAPI Backend.
        </p>
      </div>
    </div>
  );
}

function AccessDeniedPage({
  user,
  onSignOut,
}: {
  user: { email?: string | null } | null;
  onSignOut: () => void;
}) {
  return (
    <div className="login-screen">
      <div className="login-card" style={{ textAlign: "center" }}>
        <div className="login-logo" style={{ background: "#FEE2E2", color: "#DC2626" }}>!</div>

        <h1 style={{ color: "#DC2626" }}>Không có quyền truy cập</h1>

        <p>
          Tài khoản <strong>{user?.email}</strong> đã đăng nhập thành công nhưng chưa được cấp quyền Quản trị viên (Admin).
        </p>

        <div className="login-note" style={{ background: "#FEF3C7", color: "#92400E" }}>
          Hệ thống yêu cầu Custom Claim <code>admin: true</code> được cấu hình trên Firebase Auth.
        </div>

        <button
          type="button"
          className="primary-button"
          onClick={onSignOut}
          style={{ background: "#DC2626", marginTop: "20px" }}
        >
          Đăng xuất tài khoản khác
        </button>
      </div>
    </div>
  );
}

function App() {
  const [page, setPage] = useState<Page>("dashboard");
  const [sidebarOpen, setSidebarOpen] = useState(false);

  const [user, setUser] = useState<{ email?: string | null } | null>(null);
  const [isAdmin, setIsAdmin] = useState<boolean>(false);
  const [checkingAuth, setCheckingAuth] = useState<boolean>(true);
  const [authError, setAuthError] = useState<string | null>(null);
  const [authLoading, setAuthLoading] = useState<boolean>(false);

  useEffect(() => {
    const unsubscribe = onAuthStateChanged(auth, async (firebaseUser: unknown) => {
      setUser(firebaseUser as { email?: string | null } | null);
      if (firebaseUser) {
        try {
          const tokenResult = await (firebaseUser as { getIdTokenResult: (forceRefresh?: boolean) => Promise<{ claims: Record<string, unknown> }> }).getIdTokenResult(true);
          const adminClaim = tokenResult.claims.admin === true;
          console.log("[Firebase Auth Diagnostic]", {
            uid: (firebaseUser as { uid?: string }).uid,
            email: (firebaseUser as { email?: string }).email,
            admin: tokenResult.claims.admin,
            audience: tokenResult.claims.aud,
            issuer: tokenResult.claims.iss,
            subject: tokenResult.claims.sub,
            issuedAt: tokenResult.claims.iat,
            expiration: tokenResult.claims.exp,
          });
          setIsAdmin(adminClaim);
        } catch (err: unknown) {
          console.error("Lỗi kiểm tra admin claim", err);
          setIsAdmin(false);
          setAuthError("Not able to verify admin rights from server.");
        }
      } else {
        setIsAdmin(false);
      }
      setCheckingAuth(false);
    });

    return () => unsubscribe();
  }, []);

  const handleGoogleLogin = async () => {
    setAuthLoading(true);
    setAuthError(null);
    try {
      await signInWithPopup(auth, googleProvider);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Đăng nhập Google thất bại.";
      setAuthError(message);
    } finally {
      setAuthLoading(false);
    }
  };

  const handleEmailLogin = async (e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const form = e.currentTarget;
    const emailInput = (form.elements[0] as HTMLInputElement).value;
    const passInput = (form.elements[1] as HTMLInputElement).value;

    setAuthLoading(true);
    setAuthError(null);
    try {
      await signInWithEmailAndPassword(auth, emailInput, passInput);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Đăng nhập email thất bại.";
      setAuthError(message);
    } finally {
      setAuthLoading(false);
    }
  };

  const handleSignOut = async () => {
    try {
      await signOut(auth);
    } catch (err: unknown) {
      console.error("Lỗi đăng xuất", err);
    }
  };

  const changePage = (nextPage: Page) => {
    setPage(nextPage);
    setSidebarOpen(false);
  };

  if (checkingAuth) {
    return (
      <div className="app-root" style={{ display: "flex", justifyContent: "center", alignItems: "center", height: "100vh", background: "#F6FAF9" }}>
        <div style={{ textAlign: "center" }}>
          <div style={{ fontSize: "24px", fontWeight: "bold", color: "#0F6053", marginBottom: "12px" }}>MMRA Admin</div>
          <div style={{ color: "#6B7280" }}>Đang xác thực phiên đăng nhập...</div>
        </div>
      </div>
    );
  }

  if (!user) {
    return (
      <div className="app-root">
        <LoginPage
          onGoogleLogin={handleGoogleLogin}
          onEmailLogin={handleEmailLogin}
          loading={authLoading}
          error={authError}
        />
      </div>
    );
  }

  if (!isAdmin) {
    return (
      <div className="app-root">
        <AccessDeniedPage
          user={user}
          onSignOut={handleSignOut}
        />
      </div>
    );
  }

  return (
    <div className="admin-layout">
      <aside
        className={`sidebar ${
          sidebarOpen ? "sidebar-open" : ""
        }`}
      >
        <div className="brand">
          <div className="brand-logo">M</div>

          <div className="brand-text">
            <strong>MMRA</strong>
            <span>Admin Dashboard</span>
          </div>
        </div>

        <div className="sidebar-label">
          QUẢN TRỊ HỆ THỐNG
        </div>

        <nav
          className="sidebar-nav"
          aria-label="Điều hướng quản trị"
        >
          {menuItems.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`nav-item ${
                page === item.id ? "nav-active" : ""
              }`}
              onClick={() => changePage(item.id)}
            >
              <span className="nav-icon">
                {item.icon}
              </span>

              <span>{item.label}</span>
            </button>
          ))}
        </nav>

        <div className="sidebar-footer">
          <span>Phiên quản trị viên</span>
          <small>{user.email}</small>
        </div>
      </aside>

      {sidebarOpen && (
        <button
          type="button"
          className="sidebar-overlay"
          aria-label="Đóng menu"
          onClick={() => setSidebarOpen(false)}
        />
      )}

      <div className="main-area">
        <header className="topbar">
          <div className="topbar-left">
            <button
              type="button"
              className="menu-toggle"
              aria-label="Mở menu"
              onClick={() => setSidebarOpen(true)}
            >
              ☰
            </button>

            <div>
              <span className="breadcrumb">
                MMRA Admin
              </span>
              <h1>{pageTitles[page]}</h1>
            </div>
          </div>

          <div className="topbar-actions">
            <span className="status-badge" style={{ background: "#E8F7F2", color: "#0F6053" }}>
              Admin Đã Xác Thực
            </span>

            <button
              type="button"
              className="account-button"
              onClick={handleSignOut}
              style={{ background: "#FEE2E2", color: "#DC2626", border: "1px solid #FCA5A5" }}
            >
              Đăng xuất
            </button>
          </div>
        </header>

        <main className="main-content" style={{ padding: "36px" }}>
          {page === "dashboard" && <DashboardPage />}
          {page === "medicines" && <MedicinesPage />}
          {page === "audit" && <AuditLogsPage />}
          {page === "users" && <UsersPage />}
        </main>

        <footer className="app-footer">
          MMRA – Medication Management and Reminder Assistant
        </footer>
      </div>
    </div>
  );
}

export default App;
