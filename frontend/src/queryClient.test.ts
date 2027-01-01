import { describe, expect, it } from "vitest";
import { createQueryClient } from "./queryClient";

describe("createQueryClient", () => {
  it("keeps data fresh for a while, except the listening history", () => {
    const client = createQueryClient();
    const staleTime = (key: string) =>
      client.defaultQueryOptions({ queryKey: [key] }).staleTime;
    expect(staleTime("tracks")).toBe(30_000);
    expect(staleTime("recently-played")).toBe(0);
  });
});
