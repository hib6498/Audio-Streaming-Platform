/**
 * Types for API Contract v1 (see API_CONTRACT.md, sections 3 and 4).
 * Times are ISO-8601 UTC strings. Ids are numbers.
 */

export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
}

export interface UserRef {
  userId: number;
  displayName: string;
  /** Server-relative path on the auth service. Resolve with `resolveAuthUrl`. */
  avatarUrl: string;
}

/** `GET /search/users`, for logged-in users only. */
export interface UserSearchResult extends UserRef {
  username: string | null;
}

/** `GET /search/suggest` */
export interface SearchSuggestions {
  tracks: Track[];
  artists: UserRef[];
}

/** `GET /users/{id}` */
export interface PublicUser extends UserRef {
  description: string | null;
}

/** `GET /users/me` */
export interface CurrentUser extends PublicUser {
  username: string;
  email: string;
}

export type TrackStatus = "DRAFT" | "ENCODING" | "READY" | "FAILED";

export interface Track {
  trackId: number;
  title: string;
  status: TrackStatus;
  createdAt: string;
  owner: UserRef;
  featuredArtists: UserRef[];
  /** Server-relative path on the audio service. Resolve with `resolveAudioUrl`. */
  artworkUrl: string;
  /** Only set when `status` is `FAILED` and the caller is the owner. */
  failureReason: string | null;
}

export interface Playlist {
  playlistId: number;
  title: string;
  description: string | null;
  owner: UserRef;
  createdAt: string;
  artworkUrl: string;
}

/** `GET /tracks/stats` on the engagement service. */
export interface TrackStats {
  trackId: number;
  likeCount: number;
  playCount: number;
  liked: boolean;
}

export interface StreamUrl {
  url: string;
  expiresAt: string;
}

export interface UploadSession {
  uploadId: number;
  trackId: number;
  uploadUrl: string;
  method: "PUT";
  headers: Record<string, string>;
  expiresAt: string;
}

export type UploadState = "PENDING" | "COMPLETED" | "EXPIRED";

export interface UploadInfo {
  uploadId: number;
  trackId: number;
  status: UploadState;
  trackStatus: TrackStatus;
  expiresAt: string;
}

export interface CompleteUploadResponse {
  trackId: number;
  status: TrackStatus;
}

export interface TokenResponse {
  accessToken: string;
  expiresAt: string;
}

export interface RegisterResponse {
  userId: number;
  username: string;
  displayName: string;
  createdAt: string;
}

export interface FieldError {
  field: string;
  message: string;
}

/** `application/problem+json` (RFC 9457) plus the contract's `code` and `errors`. */
export interface ApiProblem {
  type: string;
  title: string;
  status: number;
  detail: string;
  instance: string;
  code: string;
  errors?: FieldError[];
}
