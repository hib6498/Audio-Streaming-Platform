import { describe, expect, it } from "vitest";
import { ensurePage, UnexpectedResponseError } from "./page";
import { bustCache, resolveApiUrl } from "./urls";

describe("ensurePage", () => {
  it("fills in missing counts from the items", () => {
    expect(ensurePage({ items: [1, 2] })).toEqual({
      items: [1, 2],
      page: 0,
      size: 2,
      totalItems: 2,
      totalPages: 1,
    });
  });

  it.each([null, "<html>", { content: [] }])("refuses %j", (data) => {
    expect(() => ensurePage(data)).toThrow(UnexpectedResponseError);
  });
});

describe("API URLs", () => {
  it("resolves server paths against the API origin", () => {
    expect(resolveApiUrl("/files/a.png")).toBe(`${window.location.origin}/files/a.png`);
    expect(resolveApiUrl(null)).toBeUndefined();
  });

  it("replaces an earlier cache-busting query", () => {
    expect(bustCache("/a.png?v=1")).toMatch(/^\/a\.png\?v=\d{2,}$/);
  });
});
