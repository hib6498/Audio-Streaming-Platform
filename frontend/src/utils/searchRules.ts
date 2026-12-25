import { getProblem, messageFor } from "@/api/errors";

// The server's limits, checked here so that no request is sent only to be refused.
export const MIN_QUERY_LENGTH = 2;
export const MAX_QUERY_LENGTH = 50;

export const isSearchable = (term: string): boolean => {
  const length = [...term.trim()].length;
  return length >= MIN_QUERY_LENGTH && length <= MAX_QUERY_LENGTH;
};

export const searchErrorMessage = (error: unknown): string =>
  getProblem(error).code === "RATE_LIMITED"
    ? "Too many searches. Wait a moment and try again."
    : messageFor(error, "Search is not available right now.");
