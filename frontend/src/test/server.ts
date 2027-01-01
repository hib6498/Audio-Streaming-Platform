import { http, HttpResponse, type JsonBodyType } from "msw";
import { setupServer } from "msw/node";

export const server = setupServer();

export const api = (path: string) => `*/api/v1${path}`;

export const problem = (status: number, code: string) =>
  HttpResponse.json({ status, code }, { status });

export const session = (accessToken: string, lifetimeMs = 15 * 60_000) => ({
  accessToken,
  expiresAt: new Date(Date.now() + lifetimeMs).toISOString(),
});

export const get = (path: string, body: JsonBodyType) =>
  http.get(api(path), () => HttpResponse.json(body));
