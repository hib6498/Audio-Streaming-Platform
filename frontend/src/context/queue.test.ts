import { beforeEach, describe, expect, it, vi } from "vitest";
import type { Track } from "@/api/types";
import { loadQueue, moved, newEntry, saveQueue } from "./queue";

const track = (trackId: number) => ({ trackId, title: `Track ${trackId}` }) as Track;
const queue = ["a", "b", "c"].map((key, i) => ({ key, track: track(i) }));
const keys = (entries: { key: string }[]) => entries.map((entry) => entry.key);

beforeEach(() => localStorage.clear());

describe("newEntry", () => {
  it("gives two entries of the same track different keys", () => {
    expect(newEntry(track(1)).key).not.toBe(newEntry(track(1)).key);
  });
});

describe("saved queue", () => {
  it("is loaded as it was saved", () => {
    saveQueue(queue);
    expect(loadQueue()).toEqual(queue);
  });

  it("starts empty when nothing was saved", () => {
    expect(loadQueue()).toEqual([]);
  });

  it.each(["not json", '{"key":"a"}', "null"])("starts empty for %s", (stored) => {
    localStorage.setItem("ripple-queue", stored);
    expect(loadQueue()).toEqual([]);
  });

  it("drops entries that are not complete", () => {
    localStorage.setItem(
      "ripple-queue",
      JSON.stringify([null, { key: "x" }, { track: track(1) }, queue[0]]),
    );
    expect(loadQueue()).toEqual([queue[0]]);
  });

  it("does not throw when storage is full or blocked", () => {
    vi.spyOn(Storage.prototype, "setItem").mockImplementation(() => {
      throw new Error("quota");
    });
    expect(() => saveQueue(queue)).not.toThrow();
  });
});

describe("moved", () => {
  it("moves an entry later or earlier without changing the original", () => {
    expect(keys(moved(queue, "a", 1))).toEqual(["b", "a", "c"]);
    expect(keys(moved(queue, "c", -2))).toEqual(["c", "a", "b"]);
    expect(keys(queue)).toEqual(["a", "b", "c"]);
  });

  it.each([
    ["a", -1],
    ["c", 1],
    ["missing", 1],
  ])("leaves the queue alone for %s moved by %i", (key, offset) => {
    expect(moved(queue, key, offset)).toBe(queue);
  });
});
