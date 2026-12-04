export type Page = "dashboard" | "medicines" | "audit" | "users" | "feedback" | "notification" | "admin-management";

export interface MenuItem {
  id: Page;
  label: string;
  icon: string;
}

export const menuItems: MenuItem[] = [
  { id: "dashboard", label: "Tổng quan", icon: "▦" },
  { id: "medicines", label: "Danh mục thuốc", icon: "▤" },
  { id: "audit", label: "Nhật ký quản trị", icon: "◷" },
  { id: "users", label: "Quản lý người dùng", icon: "users-outline" },
  { id: "feedback", label: "Feedback", icon: "message-outline" },
  { id: "notification", label: "Notification", icon: "bell-outline" },
  { id: "admin-management", label: "Admin Management", icon: "♙" },
];

export const pageTitles: Record<Page, string> = {
  dashboard: "Tổng quan hệ thống",
  medicines: "Quản lý danh mục thuốc",
  audit: "Nhật ký quản trị",
  users: "Quản lý người dùng",
  feedback: "Phản hồi người dùng",
  notification: "Thông báo hệ thống",
  "admin-management": "Admin Management",
};
