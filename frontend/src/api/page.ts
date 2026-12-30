import type { Page } from "./types";

/** Thrown when a response is not what the API contract promises. */
export class UnexpectedResponseError extends Error {
  constructor(what: string, hint?: string) {
    super(
      `Unexpected response from the server: ${what}.` +
        (hint ? ` ${hint}` : ""),
    );
    this.name = "UnexpectedResponseError";
  }
}

const BASE_URL_HINT =
  "Check that the gateway and the services are running, and VITE_API_BASE_URL " +
  "in frontend/.env if you set it (it must include /api/v1).";

/**
 * Every list endpoint answers with `{ items, page, size, totalItems, totalPages }`.
 * Anything else (an HTML page from the dev server because a base URL is
 * missing, an older backend, a proxy error page) is rejected here, so the
 * screens show their error state instead of crashing on `undefined` items.
 */
export const ensurePage = <T>(data: unknown): Page<T> => {
  if (
    typeof data !== "object" ||
    data === null ||
    !Array.isArray((data as Partial<Page<T>>).items)
  ) {
    throw new UnexpectedResponseError(
      "expected a page with an `items` array",
      BASE_URL_HINT,
    );
  }
  const page = data as Partial<Page<T>>;
  return {
    items: page.items as T[],
    page: typeof page.page === "number" ? page.page : 0,
    size: typeof page.size === "number" ? page.size : page.items!.length,
    totalItems:
      typeof page.totalItems === "number"
        ? page.totalItems
        : page.items!.length,
    totalPages: typeof page.totalPages === "number" ? page.totalPages : 1,
  };
};

export { BASE_URL_HINT };
