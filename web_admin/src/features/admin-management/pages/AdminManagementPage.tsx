import { useCallback, useEffect, useMemo, useState } from "react";
import { apiFetch } from "../../../shared/api/client";

type Member = { uid: string; email?: string; displayName?: string; role: string; status: string; createdAt?: string; updatedAt?: string; createdByUid?: string; updatedByUid?: string };
type Account = { uid: string; email: string | null; displayName: string | null };
type Audit = { logId: string; actorUid: string; targetUid: string; action: string; result: string; createdAt: string };
type ManagementResult = { auditStatus?: "recorded" | "pending" };

const operationMessage = (action: string, result: ManagementResult) =>
  result.auditStatus === "pending"
    ? `${action} đã được áp dụng, nhưng audit chưa hoàn tất. Hãy kiểm tra lịch sử quản lý quyền.`
    : `${action} thành công.`;

export function AdminManagementPage() {
  const [members, setMembers] = useState<Member[]>([]);
  const [logs, setLogs] = useState<Audit[]>([]);
  const [filter, setFilter] = useState("");
  const [email, setEmail] = useState("");
  const [account, setAccount] = useState<Account | null>(null);
  const [message, setMessage] = useState("");
  const [busy, setBusy] = useState(false);

  const refresh = useCallback(async () => {
    setBusy(true);
    try {
      const [memberResult, auditResult] = await Promise.all([
        apiFetch<{ items: Member[] }>("/api/v1/admin/management/members"),
        apiFetch<{ items: Audit[] }>("/api/v1/admin/management/management-audit-logs"),
      ]);
      setMembers(memberResult.items);
      setLogs(auditResult.items);
      setMessage("");
    } catch (error) { setMessage(error instanceof Error ? error.message : "Không tải được dữ liệu."); }
    finally { setBusy(false); }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => { void refresh(); }, 0);
    return () => window.clearTimeout(timer);
  }, [refresh]);

  const filtered = useMemo(() => members.filter((m) => `${m.uid} ${m.email ?? ""} ${m.displayName ?? ""} ${m.role} ${m.status}`.toLowerCase().includes(filter.toLowerCase())), [members, filter]);

  const lookup = async (event: React.FormEvent) => {
    event.preventDefault(); setBusy(true); setMessage(""); setAccount(null);
    try { setAccount(await apiFetch<Account>(`/api/v1/admin/management/accounts/lookup?email=${encodeURIComponent(email)}`)); }
    catch (error) { setMessage(error instanceof Error ? error.message : "Không tìm thấy tài khoản."); }
    finally { setBusy(false); }
  };

  const change = async (member: Member, action: "activate" | "deactivate" | "revoke") => {
    const verb = action === "activate" ? "kích hoạt" : action === "deactivate" ? "vô hiệu hóa quyền Admin của" : "thu hồi quyền Admin của";
    if (!window.confirm(`Xác nhận ${verb} tài khoản ${member.displayName || member.email || member.uid}?\nUID: ${member.uid}`)) return;
    setBusy(true); setMessage("");
    try {
      const result = action === "revoke"
        ? await apiFetch<ManagementResult>(`/api/v1/admin/management/members/${encodeURIComponent(member.uid)}`, { method: "DELETE" })
        : await apiFetch<ManagementResult>(`/api/v1/admin/management/members/${encodeURIComponent(member.uid)}/status`, { method: "PATCH", body: JSON.stringify({ status: action === "activate" ? "active" : "inactive" }) });
      await refresh(); setMessage(operationMessage("Cập nhật quyền Admin", result));
    } catch (error) { setMessage(error instanceof Error ? error.message : "Cập nhật thất bại."); }
    finally { setBusy(false); }
  };

  const grant = async () => {
    if (!account || !window.confirm(`Cấp quyền Admin cho ${account.displayName || "(chưa có tên)"} — ${account.email}\nUID: ${account.uid}?`)) return;
    setBusy(true); setMessage("");
    try {
      const result = await apiFetch<ManagementResult>("/api/v1/admin/management/members", { method: "POST", body: JSON.stringify({ uid: account.uid, confirmed: true }) });
      setAccount(null); setEmail(""); await refresh(); setMessage(operationMessage("Cấp quyền Admin", result));
    } catch (error) { setMessage(error instanceof Error ? error.message : "Cấp quyền thất bại."); }
    finally { setBusy(false); }
  };

  return <section className="page-content">
    <div className="page-heading"><div><h2>Quản lý Admin</h2><p>Chỉ Super Admin có thể thay đổi quyền truy cập Web Admin.</p></div></div>
    {message && <div className="login-note" role="status">{message}</div>}
    <div className="panel" style={{ padding: 24, marginBottom: 20 }}>
      <h3>Tìm tài khoản Firebase Auth</h3>
      <form onSubmit={(e) => void lookup(e)} style={{ display: "flex", gap: 12, flexWrap: "wrap" }}>
        <input className="search-input" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="email@example.com" />
        <button className="primary-button" disabled={busy}>Tìm tài khoản</button>
      </form>
      {account && <div style={{ marginTop: 16 }}><p><b>{account.displayName || "(chưa có tên)"}</b> · {account.email}<br /><small>UID: {account.uid}</small></p><button className="primary-button" disabled={busy} onClick={() => void grant()}>Xác nhận cấp Admin</button></div>}
    </div>
    <div className="panel">
      <div className="panel-header"><h3>Danh sách Admin</h3></div>
      <div className="table-toolbar"><input className="search-input" value={filter} onChange={(e) => setFilter(e.target.value)} placeholder="Lọc tên, email, UID, role, trạng thái" /><button className="primary-button" disabled={busy} onClick={() => void refresh()}>Làm mới</button></div>
      {busy && <p style={{ padding: 20 }}>Đang tải…</p>}
      {!busy && !filtered.length && <div className="empty-state"><h3>Chưa có Admin</h3><p>Tìm tài khoản Firebase Auth để cấp quyền Admin.</p></div>}
      {!!filtered.length && <div className="table-wrapper"><table><thead><tr>{["Tên", "Email", "UID", "Role", "Trạng thái", "Tạo lúc / bởi", "Cập nhật lúc / bởi", "Thao tác"].map((x) => <th key={x}>{x}</th>)}</tr></thead><tbody>{filtered.map((m) => <tr key={m.uid}><td>{m.displayName || "—"}</td><td>{m.email || "—"}</td><td>{m.uid}</td><td>{m.role}</td><td>{m.status}</td><td>{m.createdAt || "—"}<br />{m.createdByUid || "—"}</td><td>{m.updatedAt || "—"}<br />{m.updatedByUid || "—"}</td><td>{m.role === "admin" && <div style={{ display: "flex", gap: 6, flexWrap: "wrap" }}>{m.status === "active" ? <button onClick={() => void change(m, "deactivate")}>Deactivate</button> : <button onClick={() => void change(m, "activate")}>Activate</button>}<button onClick={() => void change(m, "revoke")}>Revoke</button></div>}</td></tr>)}</tbody></table></div>}
    </div>
    <div className="panel" style={{ marginTop: 20 }}><div className="panel-header"><h3>Lịch sử quản lý quyền</h3></div><div className="table-wrapper"><table><thead><tr><th>Thời gian</th><th>Actor UID</th><th>Target UID</th><th>Thao tác</th><th>Kết quả</th></tr></thead><tbody>{logs.map((log) => <tr key={log.logId}><td>{log.createdAt}</td><td>{log.actorUid}</td><td>{log.targetUid}</td><td>{log.action}</td><td>{log.result}</td></tr>)}</tbody></table>{!logs.length && <div className="empty-state"><p>Chưa có thao tác quản lý quyền.</p></div>}</div></div>
  </section>;
}
