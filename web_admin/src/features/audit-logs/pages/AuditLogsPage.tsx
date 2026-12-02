import { useState, useEffect, useCallback } from "react";
import { apiFetch } from "../../../shared/api/client";
import { EmptyState } from "../../../shared/components/EmptyState";
import type { AuditLogItem } from "../../../shared/types";

export function AuditLogsPage() {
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
