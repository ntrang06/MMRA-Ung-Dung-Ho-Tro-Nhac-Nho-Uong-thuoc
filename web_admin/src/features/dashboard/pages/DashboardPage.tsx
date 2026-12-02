import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { AdminSummary } from "../types";
import type { AuditLogItem } from "../../../shared/types";

export function DashboardPage() {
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
