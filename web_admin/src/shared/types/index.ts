export interface AuditLogItem {
  logId: string;
  actorUid: string;
  action: string;
  resourceType: string;
  resourceId: string;
  createdAt: string;
}
