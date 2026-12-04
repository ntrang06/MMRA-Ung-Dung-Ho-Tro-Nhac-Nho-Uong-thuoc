import { initializeApp } from "firebase/app";
import { getAuth, GoogleAuthProvider } from "firebase/auth";

const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY || "AIzaSyA7I_I5xVaYJ5LXt-KhlUxR2BQKCaKl1hA",
  authDomain: import.meta.env.VITE_FIREBASE_AUTH_DOMAIN || "mmra-dev.firebaseapp.com",
  projectId: import.meta.env.VITE_FIREBASE_PROJECT_ID || "mmra-dev",
  storageBucket: import.meta.env.VITE_FIREBASE_STORAGE_BUCKET || "mmra-dev.firebasestorage.app",
  messagingSenderId: import.meta.env.VITE_FIREBASE_MESSAGING_SENDER_ID || "572045438815",
  appId: import.meta.env.VITE_FIREBASE_APP_ID || "1:572045438815:web:1b0090e455f6722af0d0ea"
};

const app = initializeApp(firebaseConfig);
export const auth = getAuth(app);
export const googleProvider = new GoogleAuthProvider();
