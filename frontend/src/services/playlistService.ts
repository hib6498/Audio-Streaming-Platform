import { audioApi } from "@/api/client";
import { ensurePage } from "@/api/page";
import type { Page, Playlist, Track } from "@/api/types";

const MAX_PAGE_SIZE = 100;

/** `GET /playlists` */
const getPlaylists = async (page = 0, size = 20): Promise<Page<Playlist>> => {
  const { data } = await audioApi.get<unknown>("/playlists", {
    params: { page, size },
  });
  return ensurePage<Playlist>(data);
};

/** `GET /playlists/{id}`: metadata only. */
const getPlaylist = async (playlistId: number): Promise<Playlist> => {
  const { data } = await audioApi.get<Playlist>(`/playlists/${playlistId}`);
  return data;
};

/** `GET /playlists/{id}/tracks`: READY tracks in the order they were added. */
const getPlaylistTracks = async (
  playlistId: number,
  page = 0,
  size = 20,
): Promise<Page<Track>> => {
  const { data } = await audioApi.get<unknown>(
    `/playlists/${playlistId}/tracks`,
    { params: { page, size } },
  );
  return ensurePage<Track>(data);
};

/** `GET /users/{id}/playlists` */
const getPlaylistsForUser = async (
  userId: number,
  page = 0,
  size = 20,
): Promise<Page<Playlist>> => {
  const { data } = await audioApi.get<unknown>(
    `/users/${userId}/playlists`,
    { params: { page, size } },
  );
  return ensurePage<Playlist>(data);
};

/** Every playlist of a user (all pages), for the "Add to playlist" picker. */
const getAllPlaylistsForUser = async (userId: number): Promise<Playlist[]> => {
  const all: Playlist[] = [];
  let page = 0;
  let totalPages = 1;
  while (page < totalPages) {
    const result = await getPlaylistsForUser(userId, page, MAX_PAGE_SIZE);
    all.push(...result.items);
    totalPages = result.totalPages;
    page += 1;
  }
  return all;
};

/** `POST /playlists` -> 201 with the new playlist. */
const createPlaylist = async (
  title: string,
  description?: string,
): Promise<Playlist> => {
  const { data } = await audioApi.post<Playlist>("/playlists", {
    title,
    ...(description ? { description } : {}),
  });
  return data;
};

/** `PATCH /playlists/{id}`: owner only. `description: null` clears it. */
const updatePlaylist = async (
  playlistId: number,
  changes: { title?: string; description?: string | null },
): Promise<Playlist> => {
  const { data } = await audioApi.patch<Playlist>(
    `/playlists/${playlistId}`,
    changes,
  );
  return data;
};

/** `DELETE /playlists/{id}`: owner only; the tracks themselves stay. -> 204 */
const deletePlaylist = async (playlistId: number): Promise<void> => {
  await audioApi.delete(`/playlists/${playlistId}`);
};

/** `PUT /playlists/{id}/tracks/{trackId}` -> 204 (also when already added). */
const addToPlaylist = async (
  playlistId: number,
  trackId: number,
): Promise<void> => {
  await audioApi.put(`/playlists/${playlistId}/tracks/${trackId}`);
};

/** `DELETE /playlists/{id}/tracks/{trackId}` -> 204. */
const removeTrackFromPlaylist = async (
  playlistId: number,
  trackId: number,
): Promise<void> => {
  await audioApi.delete(`/playlists/${playlistId}/tracks/${trackId}`);
};

export {
  getPlaylists,
  getPlaylist,
  getPlaylistTracks,
  getPlaylistsForUser,
  getAllPlaylistsForUser,
  createPlaylist,
  updatePlaylist,
  deletePlaylist,
  addToPlaylist,
  removeTrackFromPlaylist,
};
