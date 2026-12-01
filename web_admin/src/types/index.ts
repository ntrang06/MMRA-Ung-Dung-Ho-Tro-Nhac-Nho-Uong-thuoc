export type Page = "dashboard" | "medicines" | "audit" | "users" | "feedback" | "notification";

export interface MenuItem {
  id: Page;
  label: string;
  icon: string;
}

export interface AdminSummary {
  totalMedicines: number;
  activeMedicines: number;
  inactiveMedicines: number;
  totalAuditLogs: number;
  apiStatus: string;
}

export interface CatalogMedicine {
  catalogId: string;
  name: string;
  strength: string;
  dosageForm: string;
  source: string;
  active: boolean;
  createdAt: string;
  updatedAt: string;
  updatedByUid: string;
}

export interface AuditLogItem {
  logId: string;
  actorUid: string;
  action: string;
  resourceType: string;
  resourceId: string;
  createdAt: string;
}

export interface UserListItem {
  uid: string;
  email: string | null;
  displayName: string | null;
  disabled: boolean;
  emailVerified: boolean;
  createdAt: string | null;
  lastSignInAt: string | null;
  isAdmin: boolean;
}

export interface FeedbackItem {
  feedbackId: string;
  userUid: string;
  userEmail: string | null;
  userName: string | null;
  type: string;
  content: string;
  createdAt: string;
  status: string;
  handledAt: string | null;
  handledByUid: string | null;
}

export interface NotificationItem {
  notificationId: string;
  title: string;
  content: string;
  targetAudience: string;
  status: string;
  sentAt: string | null;
  createdAt: string;
}
