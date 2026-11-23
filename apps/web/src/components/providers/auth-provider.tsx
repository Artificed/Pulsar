'use client';

import { createContext, useContext, useEffect, useState, ReactNode } from "react";
import { jwtDecode } from "jwt-decode";
import { endSession, getAccessToken, onSessionEnd, saveSession } from "@/features/auth/session";
import { otelLog } from "@/lib/otel/instrumentation";

interface JwtPayload {
  sub: string;
  username: string;
  email: string;
}

interface User {
  userId: string;
  username: string;
  email: string;
}

interface AuthContextType {
  isAuthenticated: boolean;
  isLoading: boolean;
  user: User | null;
  login: (accessToken: string, refreshToken: string) => void;
  logout: () => void;
}

const AuthContext = createContext<AuthContextType | undefined>(undefined);

function readUser(accessToken: string): User | null {
  try {
    const decoded = jwtDecode<JwtPayload>(accessToken);
    return {
      userId: decoded.sub,
      username: decoded.username,
      email: decoded.email,
    };
  } catch (error) {
    otelLog.error("Failed to decode access token", { error: String(error) });
    return null;
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const [isLoading, setIsLoading] = useState(true);
  const [user, setUser] = useState<User | null>(null);
  const isAuthenticated = user !== null;

  useEffect(() => {
    const unsubscribe = onSessionEnd(() => setUser(null));

    getAccessToken()
      .then((accessToken) => {
        if (accessToken) {
          setUser(readUser(accessToken));
        }
      })
      .finally(() => setIsLoading(false));

    return unsubscribe;
  }, []);

  const login = (accessToken: string, refreshToken: string) => {
    const loggedInUser = readUser(accessToken);
    if (!loggedInUser) {
      endSession();
      return;
    }

    saveSession(accessToken, refreshToken);
    setUser(loggedInUser);
    otelLog.info("User logged in successfully", {
      userId: loggedInUser.userId,
      username: loggedInUser.username
    });
  };

  const logout = () => {
    otelLog.info("User logged out", { userId: user?.userId });
    endSession();
  };

  return (
    <AuthContext.Provider value={{ isAuthenticated, isLoading, user, login, logout }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth() {
  const context = useContext(AuthContext);
  if (context === undefined) {
    throw new Error("useAuth must be used within an AuthProvider");
  }
  return context;
}
