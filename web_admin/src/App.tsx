import { useState, useEffect } from "react";
import { auth, googleProvider } from "./firebase/config";
import { signInWithPopup, signInWithEmailAndPassword, signOut, onAuthStateChanged } from "firebase/auth";
import "./App.css";

import type { Page, MenuItem } from "./types";
import { DashboardPage } from "./pages/DashboardPage";
import { MedicinesPage } from "./pages/MedicinesPage";
import { AuditLogsPage } from "./pages/AuditLogsPage";
import { UsersPage } from "./pages/UsersPage";
import { FeedbackPage } from "./pages/FeedbackPage";
import { NotificationPage } from "./pages/NotificationPage";
import { LoginPage } from "./pages/LoginPage";
import { AccessDeniedPage } from "./pages/AccessDeniedPage";

const menuItems: MenuItem[] = [
  { id: "dashboard", label: "Tổng quan", icon: "▦" },
  { id: "medicines", label: "Danh mục thuốc", icon: "▤" },
  { id: "audit", label: "Nhật ký quản trị", icon: "◷" },
  { id: "users", label: "Quản lý người dùng", icon: "👤" },
  { id: "feedback", label: "Feedback", icon: "💬" },
  { id: "notification", label: "Notification", icon: "🔔" },
];

const pageTitles: Record<Page, string> = {
  dashboard: "Tổng quan hệ thống",
  medicines: "Quản lý danh mục thuốc",
  audit: "Nhật ký quản trị",
  users: "Quản lý người dùng",
  feedback: "Phản hồi người dùng",
  notification: "Thông báo hệ thống",
};

export function App() {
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
          <img className="brand-logo" src="/mmra-logo.webp" alt="MMRA" />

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
          {page === "feedback" && <FeedbackPage />}
          {page === "notification" && <NotificationPage />}
        </main>

        <footer className="app-footer">
          MMRA – Medication Management and Reminder Assistant
        </footer>
      </div>
    </div>
  );
}

export default App;
