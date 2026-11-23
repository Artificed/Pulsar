import { jwtDecode } from "jwt-decode";
import { otelLog } from "@/lib/otel/instrumentation";
import { authService } from "./api/auth-service";

const ACCESS_TOKEN = "accessToken";
const REFRESH_TOKEN = "refreshToken";
const EXPIRY_MARGIN_MS = 30_000;

const sessionEndListeners = new Set<() => void>();
let pendingRefresh: Promise<string | null> | null = null;

const needsRefresh = (accessToken: string): boolean => {
  try {
    const { exp = 0 } = jwtDecode(accessToken);
    return exp * 1000 < Date.now() + EXPIRY_MARGIN_MS;
  } catch {
    return true;
  }
}

const refreshSession = async (): Promise<string | null> => {
  const refreshToken = localStorage.getItem(REFRESH_TOKEN);
  if (!refreshToken) {
    endSession();
    return null;
  }

  const response = await authService.refreshToken({ refreshToken });
  if (response.statusCode === 401) {
    endSession();
  }

  const loggedOutMeanwhile = !localStorage.getItem(REFRESH_TOKEN);
  if (response.error || loggedOutMeanwhile) {
    return null;
  }

  saveSession(response.payload.accessToken, response.payload.refreshToken);
  return response.payload.accessToken;
}

export const saveSession = (accessToken: string, refreshToken: string) => {
  localStorage.setItem(ACCESS_TOKEN, accessToken);
  localStorage.setItem(REFRESH_TOKEN, refreshToken);
}

export const endSession = () => {
  otelLog.info("Clearing authentication tokens");
  localStorage.removeItem(ACCESS_TOKEN);
  localStorage.removeItem(REFRESH_TOKEN);
  sessionEndListeners.forEach((listener) => listener());
}

export const onSessionEnd = (listener: () => void) => {
  sessionEndListeners.add(listener);
  return () => {
    sessionEndListeners.delete(listener);
  };
}

export const getAccessToken = async (): Promise<string | null> => {
  const accessToken = localStorage.getItem(ACCESS_TOKEN);
  if (!accessToken) {
    return null;
  }
  if (!needsRefresh(accessToken)) {
    return accessToken;
  }

  pendingRefresh ??= refreshSession().finally(() => {
    pendingRefresh = null;
  });
  return pendingRefresh;
}
