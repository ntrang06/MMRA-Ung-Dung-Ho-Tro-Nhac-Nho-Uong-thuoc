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
