import { act, renderHook, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import type { ReactNode } from "react";
import { MemoryRouter, useLocation } from "react-router-dom";
import { beforeEach, describe, expect, it } from "vitest";
import {
  clearAccessToken,
  getAccessToken,
  notifySessionLost,
  USER_CACHE_KEY,
} from "@/api/session";
import useAuth from "@/hooks/useAuth";
import { api, get, problem, server, session } from "@/test/server";
import AuthContextProvider from "./AuthContextProvider";

const user = { userId: 1, username: "asha", avatarUrl: "/a.png" };

const wrapper = ({ children }: { children: ReactNode }) => (
  <MemoryRouter>
    <AuthContextProvider>{children}</AuthContextProvider>
  </MemoryRouter>
);

const renderAuth = async () => {
  const view = renderHook(() => ({ auth: useAuth(), path: useLocation().pathname }), {
    wrapper,
  });
  await waitFor(() => expect(view.result.current.auth.isReady).toBe(true));
  return view;
};

const remember = () => localStorage.setItem(USER_CACHE_KEY, JSON.stringify(user));

beforeEach(() => clearAccessToken());

describe("AuthContextProvider", () => {
  it("makes no requests for an anonymous visitor", async () => {
    // any request would fail the test, because no handler is set up
    const { result } = await renderAuth();
    expect(result.current.auth.user).toBeNull();
  });

  it("restores the session of a returning user", async () => {
    remember();
    server.use(
      http.post(api("/auth/refresh"), () => HttpResponse.json(session("t"))),
      get("/users/me", user),
    );
    const { result } = await renderAuth();
    expect(result.current.auth.user).toEqual(user);
    expect(getAccessToken()).toBe("t");
  });

  it("forgets the user when the session is rejected", async () => {
    remember();
    server.use(
      http.post(api("/auth/refresh"), () => problem(401, "UNAUTHENTICATED")),
      http.get(api("/users/me"), () => problem(401, "UNAUTHENTICATED")),
    );
    const { result } = await renderAuth();
    expect(result.current.auth.user).toBeNull();
    expect(localStorage.getItem(USER_CACHE_KEY)).toBeNull();
  });

  it("keeps the cached user during an outage", async () => {
    remember();
    server.use(
      http.post(api("/auth/refresh"), () => problem(503, "DOWN")),
      http.get(api("/users/me"), () => problem(503, "DOWN")),
    );
    const { result } = await renderAuth();
    expect(result.current.auth.user).toEqual(user);
  });

  it("logs in, then logs out", async () => {
    server.use(
      get("/users/me", user),
      http.post(api("/auth/logout"), () => new HttpResponse(null, { status: 204 })),
    );
    const { result } = await renderAuth();

    await act(() => result.current.auth.login(session("t"), "/home"));
    expect(result.current.auth.user).toEqual(user);
    expect(result.current.path).toBe("/home");

    act(() => result.current.auth.avatarUpdated());
    expect(result.current.auth.user?.avatarUrl).toMatch(/\/a\.png\?v=/);

    act(() => result.current.auth.logout());
    expect(result.current.auth.user).toBeNull();
    expect(result.current.path).toBe("/login");
    expect(getAccessToken()).toBeNull();
  });

  it("drops the token when the profile cannot be loaded at login", async () => {
    server.use(http.get(api("/users/me"), () => problem(500, "BROKEN")));
    const { result } = await renderAuth();
    await act(async () => {
      await expect(result.current.auth.login(session("t"), "/home")).rejects.toBeDefined();
    });
    expect(getAccessToken()).toBeNull();
  });

  it("goes to the login page when the session is lost", async () => {
    server.use(get("/users/me", user));
    const { result } = await renderAuth();
    await act(() => result.current.auth.login(session("t"), null));
    act(() => notifySessionLost());
    expect(result.current.auth.user).toBeNull();
    expect(result.current.path).toBe("/login");
  });

  it("follows a sign-out made in another tab", async () => {
    server.use(get("/users/me", user));
    const { result } = await renderAuth();
    await act(() => result.current.auth.login(session("t"), null));

    act(() => {
      localStorage.removeItem(USER_CACHE_KEY);
      window.dispatchEvent(new StorageEvent("storage", { key: USER_CACHE_KEY }));
    });

    expect(result.current.auth.user).toBeNull();
    expect(getAccessToken()).toBeNull();
  });
});
