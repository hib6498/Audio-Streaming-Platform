import { http, HttpResponse } from "msw";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { api, problem, server, session } from "@/test/server";

let client: typeof import("./client");
let auth: typeof import("./session");
let sent: (string | null)[];
let lost: ReturnType<typeof vi.fn<() => void>>;

/** Accepts only the listed Authorization values and records what was sent. */
const thing = (...accepted: (string | null)[]) =>
  server.use(
    http.get(api("/thing"), ({ request }) => {
      const header = request.headers.get("authorization");
      sent.push(header);
      return accepted.includes(header)
        ? HttpResponse.json({ ok: true })
        : problem(401, "TOKEN_EXPIRED");
    }),
  );

const refreshAnswers = (answer: () => Response) =>
  server.use(http.post(api("/auth/refresh"), answer));

beforeEach(async () => {
  vi.resetModules();
  client = await import("./client");
  auth = await import("./session");
  sent = [];
  lost = vi.fn();
  auth.onSessionLost(lost);
  auth.setSession(session("old"));
});

describe("API client", () => {
  it("sends the access token", async () => {
    thing("Bearer old");
    await client.audioApi.get("/thing");
    expect(sent).toEqual(["Bearer old"]);
  });

  it("refreshes after a 401 and retries with the new token", async () => {
    thing("Bearer new");
    refreshAnswers(() => HttpResponse.json(session("new")));
    const { data } = await client.audioApi.get("/thing");
    expect(data).toEqual({ ok: true });
    expect(sent).toEqual(["Bearer old", "Bearer new"]);
  });

  it("retries only once", async () => {
    thing();
    refreshAnswers(() => HttpResponse.json(session("new")));
    await expect(client.audioApi.get("/thing")).rejects.toMatchObject({
      response: { status: 401 },
    });
    expect(sent).toHaveLength(2);
  });

  it("signs out and retries anonymously when the session is rejected", async () => {
    thing(null);
    refreshAnswers(() => problem(401, "UNAUTHENTICATED"));
    await client.audioApi.get("/thing");
    expect(sent).toEqual(["Bearer old", null]);
    expect(lost).toHaveBeenCalledOnce();
    expect(auth.getAccessToken()).toBeNull();
  });

  it("keeps the session during an outage", async () => {
    thing();
    refreshAnswers(() => problem(503, "DOWN"));
    await expect(client.audioApi.get("/thing")).rejects.toMatchObject({
      response: { status: 503 },
    });
    expect(lost).not.toHaveBeenCalled();
    expect(auth.getAccessToken()).toBe("old");
  });

  it("does not refresh for a 401 from an auth endpoint", async () => {
    server.use(http.post(api("/auth/login"), () => problem(401, "UNAUTHENTICATED")));
    await expect(client.authApi.post("/auth/login")).rejects.toBeDefined();
    expect(lost).not.toHaveBeenCalled();
  });

  it("refreshes before sending when a returning user has no token", async () => {
    auth.clearAccessToken();
    localStorage.setItem(auth.USER_CACHE_KEY, "{}");
    thing("Bearer new");
    refreshAnswers(() => HttpResponse.json(session("new")));
    await client.audioApi.get("/thing");
    expect(sent).toEqual(["Bearer new"]);
  });

  it("rejects an HTML page sent in place of data", async () => {
    server.use(http.get(api("/thing"), () => HttpResponse.html("<html></html>")));
    await expect(client.audioApi.get("/thing")).rejects.toMatchObject({
      name: "UnexpectedResponseError",
    });
  });
});
