import os
import sys

# Ensure current directory is in python path
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from firebase_admin import auth
from app.core.firebase import get_firebase_app

def diagnose():
    print("=== MMRA Firebase Token Diagnostics ===")
    try:
        app = get_firebase_app()
        print(f"1. Firebase App initialized successfully. Project ID: {app.options.get('projectId')}")
    except Exception as e:
        print(f"FAILED: Firebase App initialization error: {type(e).__name__}: {e}")
        return

    token = os.environ.get("TEST_FIREBASE_TOKEN")
    if not token:
        print("2. No TEST_FIREBASE_TOKEN environment variable provided for verification test.")
        print("   (Set TEST_FIREBASE_TOKEN environment variable to test verification)")
        return

    print("2. Verifying ID token with check_revoked=False...")
    try:
        claims = auth.verify_id_token(token, app=app, check_revoked=False)
        print(f"   SUCCESS (check_revoked=False). UID: {claims.get('uid')}, Admin claim: {claims.get('admin')}")
    except Exception as e:
        print(f"   FAILED (check_revoked=False): {type(e).__name__}: {e}")

    print("3. Verifying ID token with check_revoked=True...")
    try:
        claims = auth.verify_id_token(token, app=app, check_revoked=True)
        print(f"   SUCCESS (check_revoked=True). UID: {claims.get('uid')}, Admin claim: {claims.get('admin')}")
    except Exception as e:
        print(f"   FAILED (check_revoked=True): {type(e).__name__}: {e}")

if __name__ == "__main__":
    diagnose()
