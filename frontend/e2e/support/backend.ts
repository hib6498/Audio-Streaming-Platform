// A fake backend that answers as API_CONTRACT.md says (success shapes and error codes).
import type { BrowserContext, Route } from "@playwright/test";
import { ada, bo, makeTrack, playlist, png, readyTracks, wav } from "./data";
import { API_ORIGIN, ORIGIN, STORAGE_ORIGIN } from "./urls";

interface Call {
  method: string;
  host: string;
  path: string;
  query: URLSearchParams;
  auth?: string;
  body?: string;
}

interface Reply {
  status?: number;
  json?: unknown;
  raw?: Buffer;
  type?: string;
  headers?: Record<string, string>;
}

// a browser can only seek in audio that is served in ranges
const audioReply = (file: Buffer, range?: string): Reply => {
  const asked = range?.match(/^bytes=(\d+)-(\d*)$/);
  if (!asked) return { raw: file, type: "audio/wav", headers: { "accept-ranges": "bytes" } };
  const start = Number(asked[1]);
  const end = asked[2] ? Math.min(Number(asked[2]), file.length - 1) : file.length - 1;
  return {
    status: 206,
    raw: file.subarray(start, end + 1),
    type: "audio/wav",
    headers: {
      "accept-ranges": "bytes",
      "content-range": `bytes ${start}-${end}/${file.length}`,
    },
  };
};

const problem = (status: number, code: string): Reply => ({
  status,
  json: { type: "about:blank", title: "Error", status, detail: code, instance: "/x", code },
  type: "application/problem+json",
});

const paged = <T>(all: T[], page: number, size: number) => ({
  items: all.slice(page * size, page * size + size),
  page,
  size,
  totalItems: all.length,
  totalPages: Math.max(1, Math.ceil(all.length / size)),
});

const inMinutes = (minutes: number) => new Date(Date.now() + minutes * 60_000).toISOString();

export class FakeBackend {
  calls: Call[] = [];

  refreshOk = true;
  refreshDown = false;
  refreshTokens: string[] = [];
  refreshing = 0;
  mostRefreshing = 0;

  /** Long enough for a play to be counted only where a test asks for it. */
  audioSeconds = 0.1;
  pollCount = 0;
  uploadsCompleted = 0;
  storagePut: { headers: Record<string, string>; size: number } | null = null;
  trackPatches: { path: string; body: { title: string; featuredArtistIds: number[] } }[] = [];
  artwork: { contentType: string; body: string } | null = null;
  deletedTracks: string[] = [];
  playlistPatch: { title: string; description: string | null } | null = null;
  playlistDeleted = false;
  avatarUpload: string | null = null;
  profilePatch: { description: string } | null = null;

  likes = new Set<number>();
  plays: { trackId: number; playId: string }[] = [];
  recentlyPlayed: number[] = [];

  async attach(context: BrowserContext) {
    for (const origin of [API_ORIGIN, STORAGE_ORIGIN]) {
      await context.route(`${origin}/**`, (route) => this.handle(route));
    }
    await context.route(/fonts\.(googleapis|gstatic)\.com|cdn\.jsdelivr\.net/, (route) => route.abort());
  }

  requests(path: string | RegExp, method?: string) {
    return this.calls.filter(
      (call) =>
        (typeof path === "string" ? call.path === path : path.test(call.path)) &&
        (!method || call.method === method),
    );
  }

  private async handle(route: Route) {
    const request = route.request();
    const url = new URL(request.url());
    const headers = {
      "access-control-allow-origin": ORIGIN,
      "access-control-allow-credentials": "true",
      "access-control-allow-headers": "authorization,content-type",
      "access-control-allow-methods": "GET,POST,PUT,PATCH,DELETE,OPTIONS",
    };
    if (request.method() === "OPTIONS") return route.fulfill({ status: 204, headers });

    const call: Call = {
      method: request.method(),
      host: url.host,
      path: url.pathname.replace("/api/v1", ""),
      query: url.searchParams,
      auth: request.headers()["authorization"],
      body: request.postData() ?? undefined,
    };
    this.calls.push(call);

    let reply: Reply;
    if (url.origin === STORAGE_ORIGIN) {
      if (call.method === "PUT") {
        this.storagePut = {
          headers: request.headers(),
          size: request.postDataBuffer()?.length ?? 0,
        };
        reply = { status: 200, raw: Buffer.alloc(0), type: "text/plain" };
      } else {
        reply = audioReply(wav(this.audioSeconds), request.headers()["range"]);
      }
    } else {
      reply = await this.answer(call, request.headers()["content-type"] ?? "");
    }

    const { status = 200, json, raw, type } = reply;
    Object.assign(headers, reply.headers);
    if (status === 204) return route.fulfill({ status, headers });
    return route.fulfill({
      status,
      headers: { ...headers, "content-type": type ?? "application/json" },
      body: raw ?? JSON.stringify(json),
    });
  }

  private rejection(call: Call): Reply | null {
    if (!call.auth) return problem(401, "UNAUTHENTICATED");
    if (call.auth === "Bearer tok-old") return problem(401, "TOKEN_EXPIRED");
    return null;
  }

  private async answer(call: Call, contentType: string): Promise<Reply> {
    const { method, path, query } = call;
    if (method === "GET" && /\/(avatar|artwork)$/.test(path)) {
      return { raw: png, type: "image/png" };
    }
    if (/^\/(auth\/|users\/(me|\d+)$)/.test(path)) return this.auth(call);
    if (path === "/users/me/avatar") {
      const rejected = this.rejection(call);
      if (rejected) return rejected;
      this.avatarUpload = contentType;
      return { status: 204 };
    }
    return this.engagement(call) ?? this.audio(method, path, query, call, contentType);
  }

  private async auth(call: Call): Promise<Reply> {
    const { method, path } = call;
    if (path === "/auth/login") {
      const { password } = JSON.parse(call.body ?? "{}");
      return password === "correct horse"
        ? { json: { accessToken: "tok-1", expiresAt: inMinutes(15) } }
        : problem(401, "INVALID_CREDENTIALS");
    }
    if (path === "/auth/refresh") {
      this.mostRefreshing = Math.max(this.mostRefreshing, ++this.refreshing);
      // slow enough for overlapping refreshes to be seen
      await new Promise((done) => setTimeout(done, 100));
      this.refreshing -= 1;
      if (this.refreshDown) return problem(502, "UPSTREAM_UNAVAILABLE");
      if (!this.refreshOk) return problem(401, "REFRESH_TOKEN_INVALID");
      return {
        json: { accessToken: this.refreshTokens.shift() ?? "tok-new", expiresAt: inMinutes(15) },
      };
    }
    if (path === "/auth/logout") return { status: 204 };
    if (path === "/auth/register") return problem(409, "USERNAME_TAKEN");
    if (path === "/users/me") {
      const rejected = this.rejection(call);
      if (rejected) return rejected;
      if (method === "PATCH") this.profilePatch = JSON.parse(call.body!);
      return {
        json: {
          ...ada,
          username: "ada",
          email: "ada@example.com",
          description: this.profilePatch?.description ?? null,
        },
      };
    }
    const userId = Number(path.split("/")[2]);
    const person = userId === ada.userId ? ada : bo;
    return { json: { ...person, userId, description: "Hello there" } };
  }

  private engagement(call: Call): Reply | null {
    const { method, path, query } = call;
    const page = Number(query.get("page") ?? 0);
    const size = Number(query.get("size") ?? 20);

    if (path === "/tracks/stats") {
      const ids = (query.get("ids") ?? "").split(",").map(Number);
      return {
        json: ids.map((trackId) => ({
          trackId,
          likeCount: this.likes.has(trackId) ? 1 : 0,
          playCount: this.plays.filter((play) => play.trackId === trackId).length,
          liked: !!call.auth && this.likes.has(trackId),
        })),
      };
    }
    const like = path.match(/^\/tracks\/(\d+)\/like$/);
    const mine = like || path === "/plays" || path.startsWith("/me/likes") || path === "/me/recently-played";
    if (!mine) return null;
    // anonymous listeners are counted too
    if (path !== "/plays") {
      const rejected = this.rejection(call);
      if (rejected) return rejected;
    }
    if (like) {
      if (method === "PUT") this.likes.add(Number(like[1]));
      else this.likes.delete(Number(like[1]));
      return { status: 204 };
    }
    if (path === "/plays") {
      this.plays.push(JSON.parse(call.body!));
      return { status: 204 };
    }
    const ids = path === "/me/likes" ? [...this.likes] : this.recentlyPlayed;
    return { json: paged(ids, page, size) };
  }

  private audio(
    method: string,
    path: string,
    query: URLSearchParams,
    call: Call,
    contentType: string,
  ): Reply {
    const page = Number(query.get("page") ?? 0);
    const size = Number(query.get("size") ?? 20);
    const term = (query.get("q") ?? "").toLowerCase();

    const writes = method !== "GET";
    const personal = path === "/search/users" || path === "/me/tracks";
    if (writes || personal) {
      const rejected = this.rejection(call);
      if (rejected) return rejected;
    }

    if (path === "/tracks" && method === "GET") {
      const ids = query.get("ids");
      if (ids) return { json: ids.split(",").map((id) => makeTrack(Number(id))) };
      return { json: paged(readyTracks, page, size) };
    }
    if (path === "/search/users") {
      const people = [
        { ...ada, username: "ada" },
        { ...bo, username: "bo" },
        { userId: 12, displayName: "Bobby", username: "rob", avatarUrl: "/api/v1/users/12/avatar" },
      ];
      return {
        json: people.filter((person) =>
          term.startsWith("@")
            ? person.username.startsWith(term.slice(1))
            : person.displayName.toLowerCase().includes(term),
        ),
      };
    }
    if (path.startsWith("/search/")) {
      const songs = term === "zzzz" ? [] : readyTracks;
      const people = term === "zzzz" ? [] : [ada, bo];
      if (path === "/search/tracks") return { json: paged(songs, page, size) };
      if (path === "/search/artists") return { json: paged(people, page, size) };
      return { json: { tracks: songs.slice(0, 5), artists: people } };
    }
    if (path === "/artists") return { json: paged([ada, bo], page, size) };
    if (path === "/playlists" || /^\/users\/\d+\/playlists$/.test(path)) {
      return { json: paged([playlist], page, size) };
    }
    if (path === "/playlists/5") {
      if (method === "DELETE") {
        this.playlistDeleted = true;
        return { status: 204 };
      }
      if (method === "PATCH") this.playlistPatch = JSON.parse(call.body!);
      return { json: { ...playlist, ...this.playlistPatch } };
    }
    if (path === "/playlists/5/tracks") return { json: paged(readyTracks.slice(0, 3), page, size) };
    if (/^\/playlists\/5\/tracks\/\d+$/.test(path)) return { status: 204 };
    if (/^\/users\/\d+\/tracks$/.test(path)) {
      return { json: paged(readyTracks.slice(0, 5), page, size) };
    }
    if (path === "/me/tracks") {
      const all = [
        makeTrack(30, { status: "FAILED", owner: ada, failureReason: "ffmpeg exited 1" }),
        makeTrack(31, { status: "ENCODING", owner: ada }),
        makeTrack(1, { owner: ada }),
      ];
      const status = query.get("status");
      return { json: paged(status ? all.filter((t) => t.status === status) : all, page, size) };
    }
    if (path === "/uploads" && method === "POST") {
      return {
        status: 201,
        json: {
          uploadId: 100,
          trackId: 42,
          uploadUrl: `${STORAGE_ORIGIN}/music-store/uploads/42/source?X-Amz-Signature=abc`,
          method: "PUT",
          headers: { "Content-Type": "audio/mpeg" },
          expiresAt: inMinutes(20),
        },
      };
    }
    if (path === "/uploads/100/complete") {
      this.uploadsCompleted += 1;
      return { status: 202, json: { trackId: 42, status: "ENCODING" } };
    }
    const stream = path.match(/^\/tracks\/(\d+)\/stream-url$/);
    if (stream) {
      return {
        json: {
          url: `${STORAGE_ORIGIN}/music-store/tracks/${stream[1]}/audio.wav?X-Amz=1`,
          expiresAt: inMinutes(20),
        },
      };
    }
    if (path === "/tracks/42/artwork" && method === "PUT") {
      this.artwork = { contentType, body: call.body ?? "" };
      return { status: 204 };
    }
    const track = path.match(/^\/tracks\/(\d+)$/);
    if (track) {
      const id = Number(track[1]);
      if (method === "DELETE") {
        this.deletedTracks.push(path);
        return { status: 204 };
      }
      if (method === "PATCH") {
        const body = JSON.parse(call.body!);
        this.trackPatches.push({ path, body });
        return { json: makeTrack(id, { owner: ada, title: body.title }) };
      }
      this.pollCount += 1;
      return { json: makeTrack(id, { owner: ada, status: this.pollCount < 3 ? "ENCODING" : "READY" }) };
    }
    return problem(404, "NOT_FOUND");
  }
}
