import axios from "axios";
import { audioApi } from "@/api/client";
import { ensurePage } from "@/api/page";
import type {
  CompleteUploadResponse,
  Page,
  StreamUrl,
  Track,
  TrackStatus,
  UploadSession,
} from "@/api/types";

/** `GET /tracks`: READY tracks, newest first. */
const getTracks = async (page = 0, size = 20): Promise<Page<Track>> => {
  const { data } = await audioApi.get<unknown>("/tracks", {
    params: { page, size },
  });
  return ensurePage<Track>(data);
};

/** `GET /tracks?ids=`: the READY ones among the ids, in that order. At most 100. */
const getTracksByIds = async (ids: number[]): Promise<Track[]> => {
  if (ids.length === 0) return [];
  const { data } = await audioApi.get<Track[]>("/tracks", {
    params: { ids: ids.join(",") },
  });
  return data;
};

/** `GET /tracks/{id}`: public for READY, owner only otherwise. */
const getTrack = async (trackId: number): Promise<Track> => {
  const { data } = await audioApi.get<Track>(`/tracks/${trackId}`);
  return data;
};

/** `GET /users/{id}/tracks`: READY tracks where the user is owner or featured. */
const getTracksForUser = async (
  userId: number,
  page = 0,
  size = 20,
): Promise<Page<Track>> => {
  const { data } = await audioApi.get<unknown>(`/users/${userId}/tracks`, {
    params: { page, size },
  });
  return ensurePage<Track>(data);
};

/** `GET /me/tracks`: the caller's own tracks in every status. */
const getMyTracks = async (
  status: TrackStatus | "",
  page = 0,
  size = 20,
): Promise<Page<Track>> => {
  const { data } = await audioApi.get<unknown>("/me/tracks", {
    params: { page, size, ...(status ? { status } : {}) },
  });
  return ensurePage<Track>(data);
};

/** `GET /tracks/{id}/stream-url`: a bearer link valid for about 20 minutes. */
const getTrackStreamUrl = async (trackId: number): Promise<StreamUrl> => {
  const { data } = await audioApi.get<StreamUrl>(
    `/tracks/${trackId}/stream-url`,
  );
  return data;
};

/** `POST /uploads`: creates a draft track and a short-lived upload URL. */
const createUpload = async (body: {
  title: string;
  contentType: string;
  sizeBytes: number;
}): Promise<UploadSession> => {
  const { data } = await audioApi.post<UploadSession>("/uploads", body);
  return data;
};

/**
 * Sends the file straight to object storage.
 *
 * Uses a bare axios call on purpose: the URL is signed, so it must not carry
 * our Authorization header, and it must send exactly the headers the server
 * listed and a body of exactly `sizeBytes` bytes.
 */
const putToStorage = async (
  session: UploadSession,
  file: File,
  onProgress: (fraction: number) => void,
): Promise<void> => {
  await axios.put(session.uploadUrl, file, {
    headers: session.headers,
    onUploadProgress: (event) => {
      if (event.total) onProgress(event.loaded / event.total);
    },
  });
};

/** `POST /uploads/{id}/complete` -> 202. Safe to repeat. */
const completeUpload = async (
  uploadId: number,
): Promise<CompleteUploadResponse> => {
  const { data } = await audioApi.post<CompleteUploadResponse>(
    `/uploads/${uploadId}/complete`,
  );
  return data;
};

/** `PATCH /tracks/{id}`: owner only; send only what should change. */
const updateTrack = async (
  trackId: number,
  changes: { title?: string; featuredArtistIds?: number[] },
): Promise<Track> => {
  const { data } = await audioApi.patch<Track>(`/tracks/${trackId}`, changes);
  return data;
};

/** `PUT /tracks/{id}/artwork`: multipart, one part named `file`. -> 204 */
const uploadArtwork = async (trackId: number, file: File): Promise<void> => {
  const body = new FormData();
  body.append("file", file);
  await audioApi.put(`/tracks/${trackId}/artwork`, body);
};

/** `DELETE /tracks/{id}`: owner only; removes playlist entries, audio and artwork. -> 204 */
const deleteTrack = async (trackId: number): Promise<void> => {
  await audioApi.delete(`/tracks/${trackId}`);
};

export {
  deleteTrack,
  getTracks,
  getTracksByIds,
  getTrack,
  getTracksForUser,
  getMyTracks,
  getTrackStreamUrl,
  createUpload,
  putToStorage,
  completeUpload,
  updateTrack,
  uploadArtwork,
};
