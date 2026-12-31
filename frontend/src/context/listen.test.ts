import { describe, expect, it, vi } from "vitest";
import { advance, newListen, type Listen } from "./listen";

/** Plays second by second and returns how often the listen asked to be reported. */
const play = (listen: Listen, from: number, to: number, duration: number) => {
  let reports = 0;
  for (let position = from; position <= to; position += 1) {
    if (advance(listen, position, duration, false)) reports += 1;
  }
  return reports;
};

describe("advance", () => {
  it("counts a long track once, after 30 seconds", () => {
    const listen = newListen();
    expect(play(listen, 0, 29, 200)).toBe(0);
    expect(play(listen, 30, 90, 200)).toBe(1);
  });

  it("counts a track under a minute after half of it", () => {
    const listen = newListen();
    expect(play(listen, 0, 19, 40)).toBe(0);
    expect(advance(listen, 20, 40, false)).toBe(true);
  });

  it("ignores jumps, rewinds and movement while seeking", () => {
    const listen = newListen();
    advance(listen, 100, 200, false);
    advance(listen, 50, 200, false);
    advance(listen, 51, 200, true);
    expect(listen.heard).toBe(0);
    expect(listen.position).toBe(51);
  });

  it.each([0, NaN])("never reports while the duration is %s", (duration) => {
    expect(play(newListen(), 0, 60, duration)).toBe(0);
  });
});

describe("newListen", () => {
  it("still makes a UUID where randomUUID is missing", () => {
    vi.stubGlobal("crypto", {
      getRandomValues: (bytes: Uint8Array) => bytes.fill(7),
    });
    expect(newListen().playId).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/,
    );
  });
});
