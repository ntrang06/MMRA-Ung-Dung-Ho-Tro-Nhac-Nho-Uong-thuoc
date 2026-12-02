export function AccessDeniedPage({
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
