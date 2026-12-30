import axios from "axios";
import type { ApiProblem, FieldError } from "./types";
import { UnexpectedResponseError } from "./page";

export interface Problem {
  /** HTTP status, or `null` when there was no response (network down, CORS). */
  status: number | null;
  /** Stable machine-readable code. Branch on this, never on `detail`. */
  code: string;
  detail: string;
  errors: FieldError[];
}

export const NETWORK_ERROR = "NETWORK_ERROR";
export const UNKNOWN_ERROR = "UNKNOWN_ERROR";

const isProblemBody = (data: unknown): data is Partial<ApiProblem> =>
  typeof data === "object" && data !== null;

export const getProblem = (error: unknown): Problem => {
  if (axios.isAxiosError(error)) {
    if (!error.response) {
      return {
        status: null,
        code: NETWORK_ERROR,
        detail: "Could not reach the server.",
        errors: [],
      };
    }
    const { status, data } = error.response;
    if (isProblemBody(data) && typeof data.code === "string") {
      return {
        status,
        code: data.code,
        detail: typeof data.detail === "string" ? data.detail : "",
        errors: Array.isArray(data.errors) ? data.errors : [],
      };
    }
    return { status, code: UNKNOWN_ERROR, detail: "", errors: [] };
  }
  if (error instanceof UnexpectedResponseError) {
    return {
      status: null,
      code: "UNEXPECTED_RESPONSE",
      detail: error.message,
      errors: [],
    };
  }
  return {
    status: null,
    code: UNKNOWN_ERROR,
    detail: error instanceof Error ? error.message : "",
    errors: [],
  };
};

const MESSAGES: Record<string, string> = {
  [NETWORK_ERROR]: "Could not reach the server. Check your connection and try again.",
  INVALID_CREDENTIALS: "Invalid username or password.",
  USERNAME_TAKEN: "That username is already taken.",
  EMAIL_TAKEN: "An account with that email already exists.",
  UNAUTHENTICATED: "Please log in to continue.",
  TOKEN_EXPIRED: "Your session has expired. Please log in again.",
  TOKEN_INVALID: "Your session is not valid. Please log in again.",
  REFRESH_TOKEN_INVALID: "Your session has expired. Please log in again.",
  FORBIDDEN: "You are not allowed to do that.",
  TRACK_NOT_FOUND: "That track could not be found.",
  PLAYLIST_NOT_FOUND: "That playlist could not be found.",
  UPLOAD_NOT_FOUND: "That upload could not be found.",
  USER_NOT_FOUND: "That user could not be found.",
  NOT_FOUND: "That could not be found.",
  METHOD_NOT_ALLOWED: "That action is not available.",
  INVALID_TRACK_STATE: "That track is not in a state that allows this.",
  UPSTREAM_UNAVAILABLE: "That service is unavailable right now. Please try again.",
  UPSTREAM_TIMEOUT: "That took too long. Please try again.",
  AUTH_UNAVAILABLE: "The user service is unavailable right now. Please try again.",
  UNEXPECTED_RESPONSE: "The server sent something unexpected. Check that the API URLs are correct.",
  TRACK_NOT_READY: "That track is not ready yet.",
  UPLOAD_EXPIRED: "The upload window has passed. Start a new upload.",
  UPLOAD_OBJECT_MISSING:
    "The file was not found in storage. Start a new upload.",
  PAYLOAD_TOO_LARGE: "That file is too large.",
  UNSUPPORTED_MEDIA_TYPE: "That file type is not supported.",
  MALFORMED_REQUEST: "The request was not valid. Please try again.",
  VALIDATION_FAILED: "Some fields need fixing.",
  STORAGE_UNAVAILABLE: "Storage is unavailable right now. Please try again.",
  RATE_LIMITED: "Too many requests. Wait a moment and try again.",
  TOO_MANY_REQUESTS: "Too many attempts. Wait a moment and try again.",
  INTERNAL_ERROR: "Something went wrong on our side. Please try again.",
};

/** A human message for an error, chosen by `code`. */
export const messageFor = (
  error: unknown,
  fallback = "Something went wrong.",
): string => MESSAGES[getProblem(error).code] ?? fallback;

/** `{ field: message }` from a `VALIDATION_FAILED` response. First message wins. */
export const fieldErrors = (error: unknown): Record<string, string> => {
  const out: Record<string, string> = {};
  for (const { field, message } of getProblem(error).errors) {
    if (!(field in out)) out[field] = message;
  }
  return out;
};
