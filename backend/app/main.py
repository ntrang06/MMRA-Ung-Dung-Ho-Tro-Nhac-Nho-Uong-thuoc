
import logging

from fastapi import FastAPI
from fastapi.middleware.cors import CORSMiddleware
from starlette.requests import Request

from app.api.v1.router import api_router
from app.core.config import get_settings


settings = get_settings()
logger = logging.getLogger(__name__)

app = FastAPI(
    title=settings.app_name,
    description="Backend API for Medication Management and Reminder Assistant",
    version="0.1.0",
)

# CORS configuration for local Web Admin development
app.add_middleware(
    CORSMiddleware,
    allow_origins=[
        "http://localhost:5173",
        "http://127.0.0.1:5173",
        "http://localhost:5174",
        "http://127.0.0.1:5174",
    ],
    allow_credentials=True,
    allow_methods=["*"],
    allow_headers=["*"],
)


@app.middleware("http")
async def log_development_request_status(request: Request, call_next):
    response = await call_next(request)
    if settings.app_env.lower() == "development":
        logger.info(
            "[request-diagnostic] method=%s path=%s request_id=%s http_status=%s",
            request.method,
            request.url.path,
            request.headers.get("x-request-id", "missing"),
            response.status_code,
        )
    return response

app.include_router(
    api_router,
    prefix=settings.api_v1_prefix,
)


@app.get("/", include_in_schema=False)
def root():
    return {
        "message": "Welcome to MMRA Backend",
        "status": "running",
    }
