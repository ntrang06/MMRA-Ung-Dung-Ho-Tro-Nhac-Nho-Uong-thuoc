import { useState } from "react";

export function LoginPage({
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
