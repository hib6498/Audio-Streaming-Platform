/**
 * `avatarUrl` and `artworkUrl` are server-relative paths. The contract says to
 * resolve them against the origin of the service that served them and to use
 * them as given (never rebuild them from ids).
 */

export const AUTH_BASE_URL: string = import.meta.env.VITE_AUTH_API_BASE_URL ?? "";
export const AUDIO_BASE_URL: string =
  import.meta.env.VITE_AUDIO_API_BASE_URL ?? "";

/** Empty when the engagement service is not set up; its features are then hidden. */
export const ENGAGEMENT_BASE_URL: string =
  import.meta.env.VITE_ENGAGEMENT_API_BASE_URL ?? "";

const originOf = (baseUrl: string): string =>
  new URL(baseUrl, window.location.origin).origin;

const resolve = (path: string | null | undefined, baseUrl: string) =>
  path ? new URL(path, originOf(baseUrl)).toString() : undefined;

/** Avatars come from the auth service. */
export const resolveAuthUrl = (path: string | null | undefined) =>
  resolve(path, AUTH_BASE_URL);

/** Artwork comes from the audio service. */
export const resolveAudioUrl = (path: string | null | undefined) =>
  resolve(path, AUDIO_BASE_URL);

/**
 * Adds a cache-busting query to a server-relative path. Used once, after the
 * user uploads a new avatar: v1 sends no cache headers and the path does not
 * change, so the browser could keep showing the old image.
 */
export const bustCache = (path: string): string =>
  `${path.split("?")[0]}?v=${Date.now()}`;
