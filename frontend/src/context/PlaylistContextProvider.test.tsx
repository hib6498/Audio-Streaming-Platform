import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { act, renderHook, waitFor } from "@testing-library/react";
import { http, HttpResponse } from "msw";
import type { ReactNode } from "react";
import { describe, expect, it } from "vitest";
import usePlaylists from "@/hooks/usePlaylists";
import { api, server } from "@/test/server";
import type { AuthContextType } from "@/types/auth.type";
import AuthContext from "./AuthContext";
import PlaylistContextProvider from "./PlaylistContextProvider";

const renderPlaylists = (userId?: number) => {
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  const auth = { user: userId ? { userId } : null } as AuthContextType;
  const wrapper = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={client}>
      <AuthContext.Provider value={auth}>
        <PlaylistContextProvider>{children}</PlaylistContextProvider>
      </AuthContext.Provider>
    </QueryClientProvider>
  );
  return renderHook(() => usePlaylists(), { wrapper });
};

describe("PlaylistContextProvider", () => {
  it("has no playlists and asks for none when signed out", () => {
    expect(renderPlaylists().result.current.playlists).toEqual([]);
  });

  it("loads every page of the user's playlists", async () => {
    server.use(
      http.get(api("/users/1/playlists"), ({ request }) => {
        const page = Number(new URL(request.url).searchParams.get("page"));
        return HttpResponse.json({ items: [{ playlistId: page }], totalPages: 2 });
      }),
    );
    const { result } = renderPlaylists(1);
    await waitFor(() => expect(result.current.playlists).toHaveLength(2));
  });

  it("reloads after a playlist is created, and sends track changes", async () => {
    const titles: string[] = [];
    const calls: string[] = [];
    server.use(
      http.get(api("/users/1/playlists"), () =>
        HttpResponse.json({ items: titles.map((title) => ({ title })), totalPages: 1 }),
      ),
      http.post(api("/playlists"), async ({ request }) => {
        titles.push(((await request.json()) as { title: string }).title);
        return HttpResponse.json({}, { status: 201 });
      }),
      http.all(api("/playlists/3/tracks/9"), ({ request }) => {
        calls.push(request.method);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { result } = renderPlaylists(1);

    await act(() => result.current.createNewPlaylist("Road"));
    await waitFor(() => expect(result.current.playlists).toMatchObject([{ title: "Road" }]));

    await act(() => result.current.addTrackToPlaylist(3, 9));
    await act(() => result.current.removeFromPlaylist(3, 9));
    expect(calls).toEqual(["PUT", "DELETE"]);
  });
});
