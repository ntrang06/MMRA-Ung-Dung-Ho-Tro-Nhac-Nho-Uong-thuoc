import { useState } from "react";
import { AuditLogsPage } from "../features/audit-logs/pages/AuditLogsPage";
import { DashboardPage } from "../features/dashboard/pages/DashboardPage";
import { FeedbackPage } from "../features/feedback/pages/FeedbackPage";
import { MedicinesPage } from "../features/medicines/pages/MedicinesPage";
import { NotificationPage } from "../features/notifications/pages/NotificationPage";
import { UsersPage } from "../features/users/pages/UsersPage";
import { menuItems, pageTitles, type Page } from "./navigation/navigation";

interface AppShellProps {
  user: { email?: string | null };
  onSignOut: () => void;
}

export function AppShell({ user, onSignOut }: AppShellProps) {
  const [page, setPage] = useState<Page>("dashboard");
  const [sidebarOpen, setSidebarOpen] = useState(false);

  const changePage = (nextPage: Page) => {
    setPage(nextPage);
    setSidebarOpen(false);
  };

  return (
    <div className="admin-layout">
      <aside className={`sidebar ${sidebarOpen ? "sidebar-open" : ""}`}>
        <div className="brand">
          <img className="brand-logo" src="/mmra-logo.webp" alt="MMRA" />

          <div className="brand-text">
            <strong>MMRA</strong>
            <span>Admin Dashboard</span>
          </div>
        </div>

        <div className="sidebar-label">QUẢN TRỊ HỆ THỐNG</div>

        <nav className="sidebar-nav" aria-label="Điều hướng quản trị">
          {menuItems.map((item) => (
            <button
              key={item.id}
              type="button"
              className={`nav-item ${page === item.id ? "nav-active" : ""}`}
              onClick={() => changePage(item.id)}
            >
              <span className="nav-icon">{item.icon}</span>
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
              <span className="breadcrumb">MMRA Admin</span>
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
              onClick={onSignOut}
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
