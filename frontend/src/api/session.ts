import axios from "axios";
import { AUTH_BASE_URL } from "./urls";
import type { TokenResponse } from "./types";

const TOKEN_KEY = "aT";

export const getAccessToken = (): string | null => {
  try {
    return localStorage.getItem(TOKEN_KEY);
  } catch {
    return null;
  }
};

export const setAccessToken = (token: string): void => {
  try {
    localStorage.setItem(TOKEN_KEY, token);
  } catch {
    // Storage can be blocked; the session then lasts until the page closes.
  }
};

export const clearAccessToken = (): void => {
  try {
    localStorage.removeItem(TOKEN_KEY);
  } catch {
    // ignore
  }
};

let inflight: Promise<TokenResponse> | null = null;

/**
 * Rotates the refresh cookie and stores the new access token.
 *
 * Every caller that arrives while a refresh is running shares the same
 * promise, so they all succeed or all fail together (the refresh token is
 * single-use, so two parallel refreshes would invalidate each other).
 *
 * Uses a bare axios call on purpose: going through an instance with
 * interceptors could loop. `/auth/*` never reads the Authorization header.
 */
export const refreshAccessToken = (): Promise<TokenResponse> => {
  inflight ??= axios
    .post<TokenResponse>(`${AUTH_BASE_URL}/auth/refresh`, null, {
      withCredentials: true,
    })
    .then(({ data }) => {
      setAccessToken(data.accessToken);
      return data;
    })
    .finally(() => {
      inflight = null;
    });
  return inflight;
};

let sessionLostHandler: (() => void) | null = null;

/** Registered by the auth provider: called when the session cannot be saved. */
export const onSessionLost = (handler: (() => void) | null): void => {
  sessionLostHandler = handler;
};

export const notifySessionLost = (): void => {
  clearAccessToken();
  sessionLostHandler?.();
};
