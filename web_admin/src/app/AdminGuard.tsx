import { useEffect, useState } from "react";
import {
  onAuthStateChanged,
  signInWithEmailAndPassword,
  signInWithPopup,
  signOut,
} from "firebase/auth";
import { AccessDeniedPage } from "../features/auth/pages/AccessDeniedPage";
import { LoginPage } from "../features/auth/pages/LoginPage";
import { auth, googleProvider } from "../lib/firebase/config";
import { AppShell } from "./AppShell";
import { apiFetch } from "../shared/api/client";

export function AdminGuard() {
  const [user, setUser] = useState<{ email?: string | null } | null>(null);
  const [access, setAccess] = useState<{ isSuperAdmin: boolean } | null>(null);
  const [checkingAuth, setCheckingAuth] = useState(true);
  const [authError, setAuthError] = useState<string | null>(null);
  const [authLoading, setAuthLoading] = useState(false);

  useEffect(() => {
    const unsubscribe = onAuthStateChanged(auth, async (firebaseUser: unknown) => {
      setCheckingAuth(true);
      setAccess(null);
      setAuthError(null);
      setUser(firebaseUser as { email?: string | null } | null);
      if (firebaseUser) {
        try {
          const authenticatedUser = firebaseUser as {
            email?: string | null;
            uid?: string;
            getIdTokenResult: (forceRefresh?: boolean) => Promise<{ claims: Record<string, unknown> }>;
          };
          await authenticatedUser.getIdTokenResult(true);
          const result = await apiFetch<{ uid: string; isSuperAdmin: boolean }>("/api/v1/admin/me");
          setAccess({ isSuperAdmin: result.isSuperAdmin });
        } catch (err: unknown) {
          console.error("Lỗi kiểm tra admin claim", err);
          setAccess(null);
          setAuthError("Not able to verify admin rights from server.");
        }
      } else {
        setAccess(null);
      }
      setCheckingAuth(false);
    });

    return () => unsubscribe();
  }, []);

  const handleGoogleLogin = async () => {
    setAuthLoading(true);
    setAuthError(null);
    try {
      await signInWithPopup(auth, googleProvider);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Đăng nhập Google thất bại.";
      setAuthError(message);
    } finally {
      setAuthLoading(false);
    }
  };

  const handleEmailLogin = async (e: React.FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const form = e.currentTarget;
    const emailInput = (form.elements[0] as HTMLInputElement).value;
    const passInput = (form.elements[1] as HTMLInputElement).value;

    setAuthLoading(true);
    setAuthError(null);
    try {
      await signInWithEmailAndPassword(auth, emailInput, passInput);
    } catch (err: unknown) {
      const message = err instanceof Error ? err.message : "Đăng nhập email thất bại.";
      setAuthError(message);
    } finally {
      setAuthLoading(false);
    }
  };

  const handleSignOut = async () => {
    try {
      await signOut(auth);
    } catch (err: unknown) {
      console.error("Lỗi đăng xuất", err);
    }
  };

  if (checkingAuth) {
    return (
      <div className="app-root" style={{ display: "flex", justifyContent: "center", alignItems: "center", height: "100vh", background: "#F6FAF9" }}>
        <div style={{ textAlign: "center" }}>
          <div style={{ fontSize: "24px", fontWeight: "bold", color: "#0F6053", marginBottom: "12px" }}>MMRA Admin</div>
          <div style={{ color: "#6B7280" }}>Đang xác thực phiên đăng nhập...</div>
        </div>
      </div>
    );
  }

  if (!user) {
    return (
      <div className="app-root">
        <LoginPage
          onGoogleLogin={handleGoogleLogin}
          onEmailLogin={handleEmailLogin}
          loading={authLoading}
          error={authError}
        />
      </div>
    );
  }

  if (!access) {
    return (
      <div className="app-root">
        <AccessDeniedPage user={user} onSignOut={handleSignOut} />
      </div>
    );
  }

  return <AppShell user={user} isSuperAdmin={access.isSuperAdmin} onSignOut={handleSignOut} />;
}
