import axios from "axios";
import { API_BASE_URL } from "./urls";
import type { TokenResponse } from "./types";

/** The cached profile. Its presence is also how a new tab knows there may be a session to restore. */
export const USER_CACHE_KEY = "cache-user";

// In memory only, so that an injected script cannot read a stored token.
let accessToken: string | null = null;
let expiresAt = 0;
let receivedAt = 0;
/** Changes on every sign-out, so that a refresh that was still running cannot undo it. */
let generation = 0;

try {
  // browsers that signed in before the token moved to memory still hold a copy
  localStorage.removeItem("aT");
} catch {
  // Storage can be blocked, and then there is nothing to remove.
}

export const getAccessToken = (): string | null => accessToken;

export const setSession = (session: TokenResponse): void => {
  accessToken = session.accessToken;
  expiresAt = Date.parse(session.expiresAt);
  receivedAt = Date.now();
};

export const clearAccessToken = (): void => {
  accessToken = null;
  generation += 1;
};

/** True when a request should fetch a token before it is sent. */
export const needsRefresh = (): boolean => {
  if (accessToken === null) {
    try {
      return localStorage.getItem(USER_CACHE_KEY) !== null;
    } catch {
      return false;
    }
  }
  // the minimum age stops a fast client clock from refreshing on every request
  const now = Date.now();
  return now >= expiresAt - 30_000 && now - receivedAt > 60_000;
};

/** False for outages and rate limits, after which the session may still be good. */
export const isSessionRejected = (error: unknown): boolean =>
  axios.isAxiosError(error) && error.response?.status === 401;

/**
 * Tabs share one single-use refresh cookie, so they must take turns using it.
 * Browsers only offer locks on HTTPS and localhost.
 */
export const withRefreshLock = <T>(task: () => Promise<T>): Promise<T> =>
  navigator.locks
    ? (navigator.locks.request("auth-refresh", task) as Promise<T>)
    : task();

let inflight: Promise<TokenResponse> | null = null;

/**
 * Rotates the refresh cookie and keeps the new access token.
 *
 * Every caller that arrives while a refresh is running shares the same
 * promise, so they all succeed or all fail together (the refresh token is
 * single-use, so two parallel refreshes would invalidate each other).
 *
 * Uses a bare axios call on purpose: going through an instance with
 * interceptors could loop. `/auth/*` never reads the Authorization header.
 */
export const refreshAccessToken = (): Promise<TokenResponse> => {
  inflight ??= withRefreshLock(async () => {
    const startedIn = generation;
    const { data } = await axios.post<TokenResponse>(
      `${API_BASE_URL}/auth/refresh`,
      null,
      { withCredentials: true },
    );
    if (startedIn === generation) setSession(data);
    return data;
  }).finally(() => {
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
