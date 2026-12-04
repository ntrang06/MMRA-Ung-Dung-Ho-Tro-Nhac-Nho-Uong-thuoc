"""Super Admin only management of the Admin roster."""
import logging
from datetime import datetime, timezone
from typing import Any
from uuid import uuid4

from fastapi import APIRouter, HTTPException, Query, Response
from firebase_admin import auth
from google.api_core.exceptions import GoogleAPICallError
from pydantic import BaseModel, ConfigDict, Field

from app.api.deps import SuperAdminUser
from app.api.v1.shared import (
    ADMIN_AUDIT_LOGS_COLLECTION,
    ADMIN_MEMBERS_COLLECTION,
    ADMIN_ROLE_MANAGEMENT_CATEGORY,
    get_firestore_client,
    is_admin_role_management_audit,
)

logger = logging.getLogger(__name__)
router = APIRouter(prefix="/admin/management", tags=["Admin management"])


class GrantInput(BaseModel):
    model_config = ConfigDict(extra="forbid")
    uid: str = Field(min_length=1, max_length=128)
    confirmed: bool


class StatusInput(BaseModel):
    model_config = ConfigDict(extra="forbid")
    status: str


def _claims(uid: str, admin: bool, super_admin: bool = False) -> None:
    record = auth.get_user(uid)
    current = dict(record.custom_claims or {})
    if admin:
        current["admin"] = True
        if super_admin:
            current["superAdmin"] = True
        else:
            current.pop("superAdmin", None)
    else:
        current.pop("admin", None)
        current.pop("superAdmin", None)
    auth.set_custom_user_claims(uid, current)


def _begin_audit(db: Any, actor: str, target: str, action: str, old: dict | None, new: dict | None):
    """Persist an audit intent before changing roster or claims."""
    old_role = (old or {}).get("role")
    new_role = (new or {}).get("role")
    old_status = (old or {}).get("status")
    new_status = (new or {}).get("status")
    changes = []
    if old_role != new_role:
        changes.append(f"role: {old_role or 'none'} → {new_role or 'none'}")
    if old_status != new_status:
        changes.append(f"status: {old_status or 'none'} → {new_status or 'none'}")
    description = f"{action.replace('_', ' ').title()} · {target}"
    if changes:
        description += f" ({'; '.join(changes)})"
    ref = db.collection(ADMIN_AUDIT_LOGS_COLLECTION).document(uuid4().hex)
    ref.set({
        "actorUid": actor,
        "targetUid": target,
        "resourceType": ADMIN_MEMBERS_COLLECTION,
        "resourceId": target,
        "action": action,
        "category": ADMIN_ROLE_MANAGEMENT_CATEGORY,
        "oldRole": old_role,
        "newRole": new_role,
        "oldStatus": old_status,
        "newStatus": new_status,
        "description": description,
        "createdAt": datetime.now(timezone.utc),
        "result": "pending",
        "rosterStatus": "pending",
        "claimsSyncStatus": "pending",
        "auditStatus": "pending",
    })
    return ref


def _finish_audit(audit_ref: Any, *, result: str, roster_status: str, claims_status: str) -> bool:
    try:
        audit_ref.update({
            "result": result,
            "rosterStatus": roster_status,
            "claimsSyncStatus": claims_status,
            "auditStatus": "recorded",
        })
        return True
    except Exception as error:
        logger.error("Admin audit completion failed: %s", type(error).__name__)
        return False


def _audit_http_error(code: str, message: str, *, roster: str, claims: str, audit: str) -> HTTPException:
    return HTTPException(503, detail={
        "code": code,
        "message": message,
        "rosterStatus": roster,
        "claimsSyncStatus": claims,
        "auditStatus": audit,
    })


def _public(uid: str, data: dict) -> dict:
    return {"uid": uid, **data}


@router.get("/members")
def list_members(actor: SuperAdminUser, response: Response):
    response.headers["Cache-Control"] = "no-store"
    docs = get_firestore_client().collection(ADMIN_MEMBERS_COLLECTION).stream()
    return {"items": [_public(doc.id, doc.to_dict() or {}) for doc in docs]}


@router.get("/accounts/lookup")
def lookup_account(actor: SuperAdminUser, response: Response, email: str = Query(min_length=3, max_length=254)):
    response.headers["Cache-Control"] = "no-store"
    try:
        user = auth.get_user_by_email(email.strip())
    except auth.UserNotFoundError:
        raise HTTPException(404, detail={"code": "user_not_found", "message": "Không tìm thấy tài khoản Firebase Auth."}) from None
    return {"uid": user.uid, "email": user.email, "displayName": user.display_name}


@router.post("/members", status_code=201)
def grant_admin(payload: GrantInput, actor: SuperAdminUser, response: Response):
    response.headers["Cache-Control"] = "no-store"
    if not payload.confirmed:
        raise HTTPException(400, detail={"code": "confirmation_required", "message": "Confirm the account before granting Admin."})
    if payload.uid == actor.uid:
        raise HTTPException(400, detail={"code": "protected_super_admin", "message": "The Super Admin account cannot be changed."})

    db = get_firestore_client()
    ref = db.collection(ADMIN_MEMBERS_COLLECTION).document(payload.uid)
    try:
        user = auth.get_user(payload.uid)
    except auth.UserNotFoundError:
        raise HTTPException(404, detail={"code": "user_not_found", "message": "Firebase Auth account does not exist."}) from None

    snap = ref.get()
    old = snap.to_dict() if snap.exists else None
    if old and old.get("role") == "super_admin":
        raise HTTPException(400, detail={"code": "protected_super_admin", "message": "Super Admin cannot be changed through the Admin grant API."})

    if old and old.get("role") == "admin" and old.get("status") == "active":
        try:
            audit_ref = _begin_audit(db, actor.uid, payload.uid, "GRANT_ADMIN", old, old)
        except Exception:
            raise _audit_http_error("audit_write_failed", "Could not write audit; no permission change was made.", roster="unchanged", claims="unchanged", audit="failed") from None
        audit_recorded = _finish_audit(audit_ref, result="success", roster_status="unchanged", claims_status="unchanged")
        return {
            "member": _public(payload.uid, old),
            "idempotent": True,
            "operationStatus": "succeeded",
            "rosterStatus": "unchanged",
            "claimsSyncStatus": "unchanged",
            "auditStatus": "recorded" if audit_recorded else "pending",
        }

    now = datetime.now(timezone.utc)
    data = {
        "uid": payload.uid,
        "email": user.email,
        "displayName": user.display_name,
        "role": "admin",
        "status": "active",
        "createdAt": (old or {}).get("createdAt", now),
        "createdByUid": (old or {}).get("createdByUid", actor.uid),
        "updatedAt": now,
        "updatedByUid": actor.uid,
        "claimsSyncStatus": "pending",
    }
    try:
        audit_ref = _begin_audit(db, actor.uid, payload.uid, "GRANT_ADMIN", old, data)
    except Exception:
        raise _audit_http_error("audit_write_failed", "Could not write audit; no permission change was made.", roster="unchanged", claims="not_attempted", audit="failed") from None

    try:
        ref.set(data)
    except Exception:
        audit_recorded = _finish_audit(audit_ref, result="roster_write_failed", roster_status="failed", claims_status="not_attempted")
        raise _audit_http_error("roster_update_failed", "Could not update the admin roster.", roster="failed", claims="not_attempted", audit="recorded" if audit_recorded else "pending") from None

    try:
        _claims(payload.uid, True)
    except Exception:
        logger.exception("Admin claim sync failed for target UID")
        audit_recorded = _finish_audit(audit_ref, result="claims_sync_failed", roster_status="updated", claims_status="failed")
        raise _audit_http_error("claims_sync_failed", "Roster was updated but Custom Claims synchronization failed.", roster="updated", claims="failed", audit="recorded" if audit_recorded else "pending") from None

    data["claimsSyncStatus"] = "synced"
    try:
        ref.set(data)
    except Exception:
        audit_recorded = _finish_audit(audit_ref, result="roster_sync_marker_failed", roster_status="claims_marker_pending", claims_status="synced")
        raise _audit_http_error("roster_update_failed", "Claims were synchronized but roster sync status could not be updated.", roster="claims_marker_pending", claims="synced", audit="recorded" if audit_recorded else "pending") from None

    audit_recorded = _finish_audit(audit_ref, result="success", roster_status="updated", claims_status="synced")
    return {
        "member": _public(payload.uid, data),
        "idempotent": False,
        "operationStatus": "succeeded",
        "rosterStatus": "updated",
        "claimsSyncStatus": "synced",
        "auditStatus": "recorded" if audit_recorded else "pending",
    }


@router.patch("/members/{uid}/status")
def set_admin_status(uid: str, payload: StatusInput, actor: SuperAdminUser, response: Response):
    response.headers["Cache-Control"] = "no-store"
    if payload.status not in {"active", "inactive"}:
        raise HTTPException(422, detail="status must be active or inactive")
    if uid == actor.uid:
        raise HTTPException(400, detail={"code": "protected_super_admin", "message": "The Super Admin account cannot be changed."})

    db = get_firestore_client()
    ref = db.collection(ADMIN_MEMBERS_COLLECTION).document(uid)
    snap = ref.get()
    old = snap.to_dict() if snap.exists else None
    if not old or old.get("role") != "admin":
        raise HTTPException(404, detail={"code": "admin_not_found", "message": "Admin not found."})

    now = datetime.now(timezone.utc)
    data = {**old, "status": payload.status, "updatedAt": now, "updatedByUid": actor.uid, "claimsSyncStatus": "pending"}
    action = "ACTIVATE_ADMIN" if payload.status == "active" else "DEACTIVATE_ADMIN"
    try:
        audit_ref = _begin_audit(db, actor.uid, uid, action, old, data)
    except Exception:
        raise _audit_http_error("audit_write_failed", "Could not write audit; no permission change was made.", roster="unchanged", claims="not_attempted", audit="failed") from None

    try:
        ref.set(data)
    except Exception:
        audit_recorded = _finish_audit(audit_ref, result="roster_write_failed", roster_status="failed", claims_status="not_attempted")
        raise _audit_http_error("roster_update_failed", "Could not update the admin roster.", roster="failed", claims="not_attempted", audit="recorded" if audit_recorded else "pending") from None

    try:
        _claims(uid, payload.status == "active")
    except Exception:
        logger.exception("Admin claim sync failed for target UID")
        audit_recorded = _finish_audit(audit_ref, result="claims_sync_failed", roster_status="updated", claims_status="failed")
        raise _audit_http_error("claims_sync_failed", "Roster was updated but Custom Claims synchronization failed.", roster="updated", claims="failed", audit="recorded" if audit_recorded else "pending") from None

    data["claimsSyncStatus"] = "synced"
    try:
        ref.set(data)
    except Exception:
        audit_recorded = _finish_audit(audit_ref, result="roster_sync_marker_failed", roster_status="claims_marker_pending", claims_status="synced")
        raise _audit_http_error("roster_update_failed", "Claims were synchronized but roster sync status could not be updated.", roster="claims_marker_pending", claims="synced", audit="recorded" if audit_recorded else "pending") from None

    audit_recorded = _finish_audit(audit_ref, result="success", roster_status="updated", claims_status="synced")
    return {
        "member": _public(uid, data),
        "operationStatus": "succeeded",
        "rosterStatus": "updated",
        "claimsSyncStatus": "synced",
        "auditStatus": "recorded" if audit_recorded else "pending",
    }


@router.delete("/members/{uid}")
def revoke_admin(uid: str, actor: SuperAdminUser, response: Response):
    response.headers["Cache-Control"] = "no-store"
    if uid == actor.uid:
        raise HTTPException(400, detail={"code": "protected_super_admin", "message": "The Super Admin account cannot be revoked."})

    db = get_firestore_client()
    ref = db.collection(ADMIN_MEMBERS_COLLECTION).document(uid)
    snap = ref.get()
    old = snap.to_dict() if snap.exists else None
    if not old or old.get("role") != "admin":
        raise HTTPException(404, detail={"code": "admin_not_found", "message": "Admin not found."})

    try:
        audit_ref = _begin_audit(db, actor.uid, uid, "REVOKE_ADMIN", old, None)
    except Exception:
        raise _audit_http_error("audit_write_failed", "Could not write audit; no permission change was made.", roster="unchanged", claims="not_attempted", audit="failed") from None

    try:
        ref.delete()
    except Exception:
        audit_recorded = _finish_audit(audit_ref, result="roster_write_failed", roster_status="failed", claims_status="not_attempted")
        raise _audit_http_error("roster_update_failed", "Could not revoke access in the admin roster.", roster="failed", claims="not_attempted", audit="recorded" if audit_recorded else "pending") from None

    try:
        _claims(uid, False)
    except Exception:
        logger.exception("Admin claim sync failed after revoke")
        audit_recorded = _finish_audit(audit_ref, result="claims_sync_failed", roster_status="revoked", claims_status="failed")
        raise _audit_http_error("claims_sync_failed", "Roster access was revoked but Custom Claims synchronization failed.", roster="revoked", claims="failed", audit="recorded" if audit_recorded else "pending") from None

    audit_recorded = _finish_audit(audit_ref, result="success", roster_status="revoked", claims_status="synced")
    return {
        "uid": uid,
        "revoked": True,
        "operationStatus": "succeeded",
        "rosterStatus": "revoked",
        "claimsSyncStatus": "synced",
        "auditStatus": "recorded" if audit_recorded else "pending",
    }


@router.get("/management-audit-logs")
def list_management_audit(actor: SuperAdminUser, response: Response, limit: int = Query(default=100, ge=1, le=200)):
    response.headers["Cache-Control"] = "no-store"
    docs = get_firestore_client().collection(ADMIN_AUDIT_LOGS_COLLECTION).stream()
    items = [doc.to_dict() | {"logId": doc.id} for doc in docs if is_admin_role_management_audit(doc.to_dict() or {})]
    items.sort(key=lambda x: x.get("createdAt") or datetime.min.replace(tzinfo=timezone.utc), reverse=True)
    return {"items": items[:limit]}


@router.post("/claims/reconcile/{uid}")
def reconcile_claims(uid: str, actor: SuperAdminUser, response: Response):
    response.headers["Cache-Control"] = "no-store"
    db = get_firestore_client()
    ref = db.collection(ADMIN_MEMBERS_COLLECTION).document(uid)
    snap = ref.get()
    member = snap.to_dict() if snap.exists else None
    try:
        if member and member.get("role") in {"admin", "super_admin"} and member.get("status") == "active":
            _claims(uid, True, member.get("role") == "super_admin")
        else:
            _claims(uid, False)
        if member:
            ref.update({"claimsSyncStatus": "synced", "updatedAt": datetime.now(timezone.utc), "updatedByUid": actor.uid})
        return {"uid": uid, "claimsSyncStatus": "synced"}
    except Exception:
        logger.exception("Claims reconciliation failed")
        raise HTTPException(503, detail={"code": "claims_sync_failed", "message": "Không thể đồng bộ claims."}) from None
