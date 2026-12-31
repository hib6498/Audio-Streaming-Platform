import axios, {
  AxiosError,
  type AxiosInstance,
  type InternalAxiosRequestConfig,
} from "axios";
import { API_BASE_URL } from "./urls";
import {
  getAccessToken,
  isSessionRejected,
  needsRefresh,
  notifySessionLost,
  refreshAccessToken,
} from "./session";
import { getProblem } from "./errors";
import { BASE_URL_HINT, UnexpectedResponseError } from "./page";

interface RetryableConfig extends InternalAxiosRequestConfig {
  _retry?: boolean;
}

/** Codes where one refresh-and-retry can help (contract section 1, Authentication). */
const REFRESHABLE = new Set(["TOKEN_EXPIRED", "TOKEN_INVALID", "UNAUTHENTICATED"]);

/** `/auth/*` never reads Authorization and must never trigger a refresh. */
const isAuthPath = (url: string | undefined): boolean =>
  !!url && /^\/?auth\//.test(url);

export const createApiClient = (
  baseURL: string,
  withCredentials: boolean,
): AxiosInstance => {
  const instance = axios.create({ baseURL, withCredentials });

  instance.interceptors.request.use(async (config) => {
    if (isAuthPath(config.url)) return config;

    if (needsRefresh()) {
      try {
        await refreshAccessToken();
      } catch (error) {
        // otherwise send what we have; a 401 is handled below
        if (isSessionRejected(error)) notifySessionLost();
      }
    }
    const token = getAccessToken();
    if (token) config.headers.Authorization = `Bearer ${token}`;
    return config;
  });

  instance.interceptors.response.use(
    (response) => {
      const type = String(response.headers?.["content-type"] ?? "");
      if (type.includes("text/html")) {
        // Typically the Vite dev server answering because the base URL is wrong.
        return Promise.reject(
          new UnexpectedResponseError(
            `got HTML from ${response.config.baseURL ?? ""}${response.config.url ?? ""}`,
            BASE_URL_HINT,
          ),
        );
      }
      return response;
    },
    async (error: AxiosError) => {
      const original = error.config as RetryableConfig | undefined;
      const { status, code } = getProblem(error);

      const canRefresh =
        status === 401 &&
        REFRESHABLE.has(code) &&
        !!original &&
        !original._retry &&
        !isAuthPath(original.url);

      if (!canRefresh) return Promise.reject(error);

      original._retry = true;
      try {
        const { accessToken } = await refreshAccessToken();
        original.headers.Authorization = `Bearer ${accessToken}`;
      } catch (refreshError) {
        // An outage is not a sign-out: report it and keep the session.
        if (!isSessionRejected(refreshError)) return Promise.reject(refreshError);
        // The session is gone. Public endpoints still work without a token, so
        // retry once anonymously; login-only endpoints will answer 401 again.
        notifySessionLost();
        delete original.headers.Authorization;
      }
      return instance(original);
    },
  );

  return instance;
};

/** auth_service: needs the refresh cookie, so credentials are sent. */
export const authApi = createApiClient(API_BASE_URL, true);

/** audio_service: bearer token only, no cookies. */
export const audioApi = createApiClient(API_BASE_URL, false);

/** engagement_service: bearer token only, no cookies. */
export const engagementApi = createApiClient(API_BASE_URL, false);
