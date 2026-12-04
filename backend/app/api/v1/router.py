from fastapi import APIRouter

from app.api.v1.endpoints import (
    account_deletion,
    admin,
    admin_members,
    doses,
    family,
    family_shared,
    feedback,
    health,
    history,
    home,
    medicine_lookup,
    medicines,
    notifications,
    password_reset,
    schedules,
    session,
)

api_router = APIRouter()

api_router.include_router(health.router)
api_router.include_router(password_reset.router)
api_router.include_router(session.router)

# Account deletion requests
api_router.include_router(account_deletion.router)

api_router.include_router(schedules.router)
api_router.include_router(doses.router)
api_router.include_router(history.router)
api_router.include_router(home.router)
api_router.include_router(medicines.router)
api_router.include_router(medicine_lookup.router)

# Feedback & Notifications
api_router.include_router(feedback.router)
api_router.include_router(notifications.router)

# Family
api_router.include_router(family.router)
api_router.include_router(family_shared.router)

# Admin
api_router.include_router(admin.router)
api_router.include_router(admin_members.router)
api_router.include_router(feedback.admin_router)
api_router.include_router(notifications.admin_router)
