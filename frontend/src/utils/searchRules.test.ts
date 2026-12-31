import { AxiosError, type AxiosResponse } from "axios";
import { describe, expect, it } from "vitest";
import { isSearchable, MAX_QUERY_LENGTH, searchErrorMessage } from "./searchRules";

describe("isSearchable", () => {
  it.each([
    ["a", false],
    ["  a  ", false],
    ["ab", true],
    // one character, although it is two UTF-16 units
    ["🎵", false],
    ["a".repeat(MAX_QUERY_LENGTH), true],
    ["a".repeat(MAX_QUERY_LENGTH + 1), false],
  ])("answers %j with %s", (term, expected) => {
    expect(isSearchable(term)).toBe(expected);
  });
});

describe("searchErrorMessage", () => {
  it("has its own wording for a rate limit", () => {
    const limited = new AxiosError("failed", undefined, undefined, undefined, {
      status: 429,
      data: { code: "RATE_LIMITED" },
    } as AxiosResponse);
    expect(searchErrorMessage(limited)).toContain("Too many searches");
  });

  it("falls back to a general message", () => {
    expect(searchErrorMessage(new Error("x"))).toBe("Search is not available right now.");
  });
});
