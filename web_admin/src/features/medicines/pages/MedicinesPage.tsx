import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { CatalogMedicine } from "../types";

const CATALOG_PAGE_SIZE = 20;

export function MedicinesPage() {
  const [medicines, setMedicines] = useState<CatalogMedicine[]>([]);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState<string>("");
  const [total, setTotal] = useState(0);
  const [page, setPage] = useState(1);
  const [sourceFilter, setSourceFilter] = useState("");
  const [statusFilter, setStatusFilter] = useState("");

  const [showAddModal, setShowAddModal] = useState<boolean>(false);
  const [editingMedicine, setEditingMedicine] = useState<CatalogMedicine | null>(null);

  const [formName, setFormName] = useState<string>("");
  const [formActiveIngredient, setFormActiveIngredient] = useState<string>("");
  const [formStrength, setFormStrength] = useState<string>("");
  const [formDosageForm, setFormDosageForm] = useState<string>("");
  const [formSource, setFormSource] = useState<string>("admin");
  const [formManufacturer, setFormManufacturer] = useState<string>("");
  const [formActive, setFormActive] = useState<boolean>(true);
  const [formSubmitting, setFormSubmitting] = useState<boolean>(false);
  const [formError, setFormError] = useState<string | null>(null);

  const fetchMedicines = useCallback((query = "", showLoading = true, targetPage = 1, targetSource = "", targetStatus = "") => {
    if (showLoading) {
      setLoading(true);
    }
    setError(null);
    const params = new URLSearchParams({ page: String(targetPage), pageSize: String(CATALOG_PAGE_SIZE) });
    if (query) params.set("search", query);
    if (targetSource) params.set("sourceSystem", targetSource);
    if (targetStatus) params.set("active", targetStatus);
    const endpoint = `/api/v1/admin/medicines?${params.toString()}`;

    apiFetch<{ items: CatalogMedicine[]; total: number; page: number }>(endpoint)
      .then((res) => {
        setMedicines(res.items || []);
        setTotal(res.total || 0);
        setPage(res.page || targetPage);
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
    fetchMedicines(searchQuery, true, 1, sourceFilter, statusFilter);
  };

  const openAddModal = () => {
    setEditingMedicine(null);
    setFormName("");
    setFormActiveIngredient("");
    setFormStrength("");
    setFormDosageForm("");
    setFormSource("admin");
    setFormManufacturer("");
    setFormActive(true);
    setFormError(null);
    setShowAddModal(true);
  };

  const openEditModal = (med: CatalogMedicine) => {
    setEditingMedicine(med);
    setFormName(med.name);
    setFormActiveIngredient(med.activeIngredient || "");
    setFormStrength(med.strength);
    setFormDosageForm(med.dosageForm);
    setFormSource(med.source);
    setFormManufacturer(med.manufacturer || "");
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
            activeIngredient: formActiveIngredient,
            strength: formStrength,
            dosageForm: formDosageForm,
            source: formSource,
            manufacturer: formManufacturer,
            active: formActive,
          }),
        });
      } else {
        await apiFetch("/api/v1/admin/medicines", {
          method: "POST",
          body: JSON.stringify({
            name: formName,
            activeIngredient: formActiveIngredient,
            strength: formStrength,
            dosageForm: formDosageForm,
            source: formSource,
            manufacturer: formManufacturer,
          }),
        });
      }
      setShowAddModal(false);
      fetchMedicines(searchQuery, true, page, sourceFilter, statusFilter);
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
      fetchMedicines(searchQuery, true, page, sourceFilter, statusFilter);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Lỗi không xác định";
      alert(`Lỗi khi ẩn thuốc: ${message}`);
    }
  };

  const pageCount = Math.max(1, Math.ceil(total / CATALOG_PAGE_SIZE));
  const sourceSystemLabels: Record<CatalogMedicine["sourceSystem"], string> = {
    openfda: "openFDA (Mỹ)",
    drug_admin_vn: "Cục Quản lý Dược (Việt Nam)",
    health_canada: "Health Canada",
    manual: "Admin nhập thủ công",
  };

  const sourceLabel = (medicine: CatalogMedicine) => {
    const canonical = sourceSystemLabels[medicine.sourceSystem] || medicine.source;
    return medicine.sourceSystem === "manual" && medicine.source && medicine.source !== "admin"
      ? `${canonical} · ${medicine.source}`
      : canonical;
  };
  const duplicateReviewLabel = (medicine: CatalogMedicine) => {
    if (medicine.duplicateReviewReason === "duplicate_source_identity") return "Trùng mã nguồn";
    if (medicine.duplicateReviewReason === "matching_product_details") return "Nghi trùng nội dung";
    return "Cờ trùng cũ · cần đối chiếu";
  };
  const duplicateReviewDescription = (medicine: CatalogMedicine) => {
    if (medicine.duplicateReviewReason === "duplicate_source_identity") {
      return "Có nhiều document dùng cùng sourceSystem + sourceRecordId. Không tự gộp hoặc xóa.";
    }
    if (medicine.duplicateReviewReason === "matching_product_details") {
      return "Tên gần giống và thành phần, hàm lượng, dạng bào chế, nhà sản xuất trùng khớp.";
    }
    return "Được gắn cờ bởi quy tắc cũ; cần rà soát thủ công trước khi kết luận.";
  };

  return (
    <div className="page-content page-content-wide">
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
          <button className="primary-button" onClick={() => fetchMedicines(searchQuery, true, page, sourceFilter, statusFilter)} style={{ padding: "6px 12px", fontSize: "12px" }}>Thử lại</button>
        </div>
      )}

      <section className="medicine-panel">
        <form onSubmit={handleSearchSubmit} className="medicine-toolbar">
          <input
            type="search"
            className="medicine-search-input"
            placeholder="Tìm kiếm tên thuốc, hoạt chất, hàm lượng, dạng..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            aria-label="Tìm kiếm thuốc"
          />
          <select className="medicine-select" aria-label="Lọc theo nguồn" value={sourceFilter} onChange={(event) => setSourceFilter(event.target.value)}>
            <option value="">Tất cả nguồn</option>
            <option value="openfda">openFDA (Mỹ)</option>
            <option value="drug_admin_vn">Cục Quản lý Dược (Việt Nam)</option>
            <option value="health_canada">Health Canada</option>
            <option value="manual">Admin nhập thủ công</option>
          </select>
          <select className="medicine-select" aria-label="Lọc theo trạng thái" value={statusFilter} onChange={(event) => setStatusFilter(event.target.value)}>
            <option value="">Mọi trạng thái</option>
            <option value="true">Đang hoạt động</option>
            <option value="false">Đã ẩn</option>
          </select>
          <button type="submit" className="primary-button">
            Tìm kiếm
          </button>
        </form>

        <div className="medicine-table-scroll">
          <table className="medicine-table">
            <<colgroup>
               <col style={{ width: "240px" }} />
               <col style={{ width: "260px" }} />
               <col style={{ width: "160px" }} />
               <col style={{ width: "190px" }} />
               <col style={{ width: "230px" }} />
               <col style={{ width: "170px" }} />
               <col style={{ width: "230px" }} />
               <col style={{ width: "200px" }} />
               <col style={{ width: "220px" }} />
             </colgroup>
            <thead>
              <tr>
                <th>Tên thuốc</th>
                <th>Hoạt chất</th>
                <th>Hàm lượng</th>
                <th>Dạng bào chế</th>
                <th>Nhà sản xuất</th>
                <th>Nguồn</th>
                <th>Mã nguồn / ID</th>
                <th>Trạng thái</th>
                <th>Thao tác</th>
              </tr>
            </thead>
            <tbody>
              {loading && medicines.length === 0 ? (
                <tr>
                  <td colSpan={9} style={{ textAlign: "center", padding: "32px", color: "#6B7280" }}>
                    Đang tải danh mục thuốc...
                  </td>
                </tr>
              ) : medicines.length === 0 ? (
                <tr>
                  <td colSpan={9}>
                    <EmptyState
                      title="Không tìm thấy thuốc"
                      description="Danh mục thuốc dùng chung hiện chưa có dữ liệu hoặc không khớp từ khóa tìm kiếm."
                    />
                  </td>
                </tr>
              ) : (
                medicines.map((med) => (
                  <tr key={med.catalogId}>
                    <td title={med.name}>
                      <strong className="medicine-cell-text">{med.name}</strong>
                      {med.duplicateReviewStatus === "needs_review" && (
                        <span className="medicine-review-badge" title={`${duplicateReviewDescription(med)} ${med.possibleDuplicateCatalogIds?.length ?? 0} đối tượng liên quan.`}>
                          {duplicateReviewLabel(med)}
                        </span>
                      )}
                    </td>
                    <td title={med.activeIngredient || "Chưa có hoạt chất"}>
                      <span className="medicine-cell-text">{med.activeIngredient || "—"}</span>
                    </td>
                    <td title={med.strength || "Chưa có hàm lượng"}>
                      <span className="medicine-cell-text">{med.strength || "—"}</span>
                    </td>
                    <td title={med.dosageForm || "Chưa có dạng bào chế"}>
                      <span className="medicine-cell-text">{med.dosageForm || "—"}</span>
                    </td>
                    <td title={med.manufacturer || "Chưa có nhà sản xuất"}>
                      <span className="medicine-cell-text">{med.manufacturer || "—"}</span>
                    </td>
                    <td title={med.source}>
                      <span className="medicine-cell-text">{sourceLabel(med)}</span>
                    </td>
                    <td title={med.sourceRecordId ? `Mã nguồn: ${med.sourceRecordId}` : `Mã danh mục nội bộ: ${med.catalogId}`}>
                      <code className="medicine-source-id">{med.sourceRecordId || `CATALOG:${med.catalogId}`}</code>
                    </td>
                    <td>
                      <span className="status-badge" style={{ background: med.active ? "#E8F7F2" : "#FEF3C7", color: med.active ? "#0F6053" : "#92400E", border: med.active ? "1px solid #CCE6E0" : "1px solid #FDE68A" }}>
                        {med.active ? "Hoạt động" : "Tạm ẩn"}
                      </span>
                    </td>
                    <td>
                      <div className="medicine-actions">
                        <button
                          type="button"
                          className="medicine-btn-edit"
                          onClick={() => openEditModal(med)}
                        >
                          Sửa
                        </button>
                        <button
                          type="button"
                          className="medicine-btn-hide"
                          onClick={() => handleDeleteMedicine(med.catalogId)}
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
        <div className="medicine-pagination">
          <span>{total} thuốc · Trang {page} / {pageCount}</span>
          <div style={{ display: "flex", gap: "8px" }}>
            <button type="button" className="medicine-btn-edit" disabled={page <= 1 || loading} onClick={() => fetchMedicines(searchQuery, true, page - 1, sourceFilter, statusFilter)}>Trước</button>
            <button type="button" className="medicine-btn-edit" disabled={page >= pageCount || loading} onClick={() => fetchMedicines(searchQuery, true, page + 1, sourceFilter, statusFilter)}>Tiếp</button>
          </div>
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
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Hoạt chất</label>
                <input
                  type="text"
                  value={formActiveIngredient}
                  onChange={(e) => setFormActiveIngredient(e.target.value)}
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
                <label style={{ display: "block", fontSize: "13px", fontWeight: 600, marginBottom: "4px" }}>Nhà sản xuất</label>
                <input
                  type="text"
                  value={formManufacturer}
                  onChange={(e) => setFormManufacturer(e.target.value)}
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
