import { onAuthStateChanged } from "firebase/auth";
import { auth } from "../../lib/firebase/config";

const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || "https://mmra-api.onrender.com";
const IS_DEV = import.meta.env.DEV;

export class ApiError extends Error {
  status: number;
  data?: unknown;

  constructor(status: number, message: string, data?: unknown) {
    super(message);
    this.status = status;
    this.data = data;
    this.name = "ApiError";
  }
}

let observedUser = auth.currentUser;
let authSessionGeneration = 0;
let markAuthObserverReady!: () => void;
const authObserverReady = new Promise<void>((resolve) => {
  markAuthObserverReady = resolve;
});
let isFirstAuthEvent = true;

onAuthStateChanged(auth, (user: typeof auth.currentUser) => {
  if (user !== observedUser) {
    observedUser = user;
    authSessionGeneration += 1;
  }
  if (isFirstAuthEvent) {
    isFirstAuthEvent = false;
    markAuthObserverReady();
  }
});

async function getCurrentSession() {
  await auth.authStateReady();
  await authObserverReady;
  const user = auth.currentUser;
  if (!user || user !== observedUser) {
    throw new ApiError(401, "Không tìm thấy phiên đăng nhập hiện tại. Vui lòng đăng nhập lại.");
  }
  return { user, generation: authSessionGeneration };
}

async function tokenFingerprint(token: string): Promise<string | null> {
  if (!IS_DEV || !globalThis.crypto?.subtle) return null;
  try {
    const digest = await globalThis.crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
    return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0"))
      .join("")
      .slice(0, 12);
  } catch {
    return null;
  }
}

function getStatusCategory(status: number): string {
  if (status === 401) return "authentication_rejected";
  if (status === 403) return "permission_denied";
  if (status === 503) return "backend_unavailable";
  if (status >= 500) return "backend_error";
  return "http_error";
}

async function request<T>(
  endpoint: string,
  options: RequestInit,
  user: NonNullable<typeof auth.currentUser>,
  generation: number,
  requestId: string,
  attempt: number
): Promise<T> {
  const token = await user.getIdToken(attempt > 1);
  if (auth.currentUser !== user || authSessionGeneration !== generation) {
    throw new ApiError(0, "Đã hủy request vì phiên đăng nhập đã thay đổi.");
  }

  const method = (options.method || "GET").toUpperCase();
  const url = `${API_BASE_URL}${endpoint.startsWith("/") ? endpoint : `/${endpoint}`}`;
  const headers = new Headers(options.headers || {});
  headers.set("Content-Type", "application/json");
  headers.set("Authorization", `Bearer ${token}`);
  if (IS_DEV) headers.set("X-Request-ID", requestId);

  const fingerprint = await tokenFingerprint(token);
  if (auth.currentUser !== user || authSessionGeneration !== generation) {
    throw new ApiError(0, "Đã hủy request vì phiên đăng nhập đã thay đổi.");
  }

  if (IS_DEV) {
    console.info("[Admin API request]", {
      requestId,
      attempt,
      sessionId: `auth-${generation}`,
      uid: user.uid,
      tokenFingerprint: fingerprint ?? "unavailable",
      tokenSource: attempt > 1 ? "getIdToken(true)" : "getIdToken()",
      method,
      url,
    });
  }

  let response: Response;
  try {
    response = await fetch(url, {
      ...options,
      headers,
    });
  } catch (error) {
    if (IS_DEV) {
      console.warn("[Admin API result]", {
        requestId,
        attempt,
        sessionId: `auth-${generation}`,
        uid: user.uid,
        tokenFingerprint: fingerprint ?? "unavailable",
        tokenSource: attempt > 1 ? "getIdToken(true)" : "getIdToken()",
        method,
        url,
        category: auth.currentUser !== user || authSessionGeneration !== generation
          ? "stale_session_request_failed"
          : "network_error",
        errorName: error instanceof Error ? error.name : "UnknownError",
      });
    }
    throw new ApiError(0, "Không kết nối được máy chủ. Vui lòng kiểm tra kết nối mạng.");
  }

  if (auth.currentUser !== user || authSessionGeneration !== generation) {
    if (IS_DEV) {
      console.info("[Admin API result]", {
        requestId,
        attempt,
        sessionId: `auth-${generation}`,
        uid: user.uid,
        tokenFingerprint: fingerprint ?? "unavailable",
        status: response.status,
        category: "stale_session_response_ignored",
      });
    }
    throw new ApiError(0, "Đã bỏ qua phản hồi từ phiên đăng nhập cũ.");
  }

  let diagnosticBody: string | undefined;
  if (!response.ok && IS_DEV) {
    try {
      diagnosticBody = (await response.clone().text())
        .replace(/eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+/g, "[JWT REDACTED]")
        .replace(/((?:authorization|access_token|id_token|refresh_token)["'\s:=]+)[^"'\s,}]+/gi, "$1[REDACTED]")
        .slice(0, 1200);
    } catch {
      diagnosticBody = "[unavailable]";
    }
  }

  if (IS_DEV) {
    console.info("[Admin API result]", {
      requestId,
      attempt,
      sessionId: `auth-${generation}`,
      uid: user.uid,
      tokenFingerprint: fingerprint ?? "unavailable",
      tokenSource: attempt > 1 ? "getIdToken(true)" : "getIdToken()",
      method,
      url,
      status: response.status,
      category: getStatusCategory(response.status),
      ...(diagnosticBody === undefined ? {} : { responseBody: diagnosticBody }),
    });
  }

  if (response.status === 401 && attempt === 1 && method === "GET") {
    return request<T>(endpoint, options, user, generation, requestId, 2);
  }
  if (response.status === 401) {
    throw new ApiError(401, "Phiên đăng nhập đã hết hạn hoặc không hợp lệ. Vui lòng đăng nhập lại.");
  }
  if (response.status === 403) {
    throw new ApiError(403, "Bạn không có quyền truy cập chức năng quản trị này.");
  }

  if (!response.ok) {
    let errorData: unknown;
    try {
      errorData = await response.json();
    } catch {
      errorData = null;
    }
    if (auth.currentUser !== user || authSessionGeneration !== generation) {
      throw new ApiError(0, "Đã bỏ qua phản hồi từ phiên đăng nhập cũ.");
    }

    let message = `Yêu cầu thất bại (HTTP ${response.status})`;
    if (errorData && typeof errorData === "object") {
      const detail = (errorData as Record<string, unknown>).detail;
      if (typeof detail === "string") message = detail;
      else if (detail && typeof detail === "object" && typeof (detail as Record<string, unknown>).message === "string") {
        message = (detail as Record<string, string>).message;
      }
    }
    throw new ApiError(response.status, message, errorData);
  }

  if (response.status === 204) return {} as T;
  let data: T;
  try {
    data = await response.json() as T;
  } catch {
    data = {} as T;
  }
  if (auth.currentUser !== user || authSessionGeneration !== generation) {
    throw new ApiError(0, "Đã bỏ qua phản hồi từ phiên đăng nhập cũ.");
  }
  return data;
}

let nextRequestId = 0;

export async function apiFetch<T = unknown>(endpoint: string, options: RequestInit = {}): Promise<T> {
  nextRequestId += 1;
  const requestId = `${Date.now().toString(36)}-${nextRequestId.toString(36)}`;
  let session: Awaited<ReturnType<typeof getCurrentSession>>;
  try {
    session = await getCurrentSession();
  } catch (error) {
    if (IS_DEV && error instanceof ApiError && error.status === 401) {
      console.warn("[Admin API result]", {
        requestId,
        method: (options.method || "GET").toUpperCase(),
        url: `${API_BASE_URL}${endpoint.startsWith("/") ? endpoint : `/${endpoint}`}`,
        category: "no_current_authenticated_user",
        status: null,
      });
    }
    throw error;
  }
  return request<T>(endpoint, options, session.user, session.generation, requestId, 1);
}
