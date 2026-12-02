import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { CatalogMedicine } from "../types";

export function MedicinesPage() {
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
