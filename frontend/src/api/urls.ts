/**
 * `avatarUrl` and `artworkUrl` are server-relative paths. The contract says to
 * resolve them against the origin of the API that served them and to use
 * them as given (never rebuild them from ids).
 */

/** The gateway, which fronts every service. Relative by default, so the app and the API share an origin. */
export const API_BASE_URL: string =
  import.meta.env.VITE_API_BASE_URL || "/api/v1";

/** Set to "false" when the engagement service is not running; its features are then hidden. */
export const ENGAGEMENT_ENABLED: boolean =
  import.meta.env.VITE_ENGAGEMENT_ENABLED !== "false";

/** For avatars and artwork. */
export const resolveApiUrl = (path: string | null | undefined) =>
  path
    ? new URL(path, new URL(API_BASE_URL, window.location.origin)).toString()
    : undefined;

/**
 * Adds a cache-busting query to a server-relative path. Used once, after the
 * user uploads a new avatar: v1 sends no cache headers and the path does not
 * change, so the browser could keep showing the old image.
 */
export const bustCache = (path: string): string =>
  `${path.split("?")[0]}?v=${Date.now()}`;
