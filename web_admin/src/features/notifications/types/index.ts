export interface NotificationItem {
  notificationId: string;
  title: string;
  content: string;
  targetAudience: string;
  status: string;
  sentAt: string | null;
  createdAt: string;
}
