import { delay, http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, problem, server, session } from "@/test/server";

type Session = typeof import("./session");
let subject: Session;
let refreshes: number;

const answerRefresh = (wait = 0) =>
  server.use(
    http.post(api("/auth/refresh"), async () => {
      refreshes += 1;
      await delay(wait);
      return HttpResponse.json(session(`token-${refreshes}`));
    }),
  );

beforeEach(async () => {
  refreshes = 0;
  // the token lives in module state, so every test needs its own copy
  vi.resetModules();
  subject = await import("./session");
});

describe("needsRefresh", () => {
  it("is false for an anonymous visitor", () => {
    expect(subject.needsRefresh()).toBe(false);
  });

  it("is true for a returning user with no token yet", () => {
    localStorage.setItem(subject.USER_CACHE_KEY, "{}");
    expect(subject.needsRefresh()).toBe(true);
  });

  it("waits until the token is about to expire", () => {
    vi.useFakeTimers();
    subject.setSession(session("a", 120_000));
    vi.advanceTimersByTime(80_000);
    expect(subject.needsRefresh()).toBe(false);
    vi.advanceTimersByTime(15_000);
    expect(subject.needsRefresh()).toBe(true);
    vi.useRealTimers();
  });

  it("does not refresh a token that has only just arrived", () => {
    subject.setSession(session("a", -1000));
    expect(subject.needsRefresh()).toBe(false);
  });
});

describe("refreshAccessToken", () => {
  it("shares one request between callers that arrive together", async () => {
    answerRefresh(10);
    const [first, second] = await Promise.all([
      subject.refreshAccessToken(),
      subject.refreshAccessToken(),
    ]);
    expect(refreshes).toBe(1);
    expect(first).toBe(second);
    expect(subject.getAccessToken()).toBe("token-1");
  });

  it("asks again after the previous refresh has finished", async () => {
    answerRefresh();
    await subject.refreshAccessToken();
    await subject.refreshAccessToken();
    expect(refreshes).toBe(2);
  });

  it("does not undo a sign-out that happened while it was running", async () => {
    answerRefresh(20);
    const running = subject.refreshAccessToken();
    await vi.waitFor(() => expect(refreshes).toBe(1));
    subject.clearAccessToken();
    await running;
    expect(subject.getAccessToken()).toBeNull();
  });

  it("tells a rejected session apart from an outage", async () => {
    server.use(http.post(api("/auth/refresh"), () => problem(401, "UNAUTHENTICATED")));
    const rejected = await subject.refreshAccessToken().catch((e: unknown) => e);
    server.use(http.post(api("/auth/refresh"), () => problem(503, "DOWN")));
    const outage = await subject.refreshAccessToken().catch((e: unknown) => e);

    expect(subject.isSessionRejected(rejected)).toBe(true);
    expect(subject.isSessionRejected(outage)).toBe(false);
  });
});
