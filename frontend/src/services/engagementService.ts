import { engagementApi } from "@/api/client";
import { ensurePage } from "@/api/page";
import type { Page, TrackStats } from "@/api/types";

const MAX_IDS = 100;

interface Waiting {
  resolve: (stats: TrackStats) => void;
  reject: (error: unknown) => void;
}

let waiting = new Map<number, Waiting[]>();

const settle = async (batch: Map<number, Waiting[]>, ids: number[]) => {
  try {
    const { data } = await engagementApi.get<TrackStats[]>("/tracks/stats", {
      params: { ids: ids.join(",") },
    });
    const byId = new Map(data.map((stats) => [stats.trackId, stats]));
    for (const id of ids) {
      const stats = byId.get(id);
      batch.get(id)?.forEach((w) =>
        stats ? w.resolve(stats) : w.reject(new Error("No stats returned")),
      );
    }
  } catch (error) {
    ids.forEach((id) => batch.get(id)?.forEach((w) => w.reject(error)));
  }
};

const flush = () => {
  const batch = waiting;
  waiting = new Map();
  const ids = [...batch.keys()];
  for (let i = 0; i < ids.length; i += MAX_IDS) {
    void settle(batch, ids.slice(i, i + MAX_IDS));
  }
};

/**
 * Every track card asks for its own counts; the requests made in the same tick
 * are sent as one.
 */
export const getTrackStats = (trackId: number): Promise<TrackStats> =>
  new Promise((resolve, reject) => {
    if (waiting.size === 0) setTimeout(flush, 0);
    waiting.set(trackId, [...(waiting.get(trackId) ?? []), { resolve, reject }]);
  });

export const setTrackLiked = async (
  trackId: number,
  liked: boolean,
): Promise<void> => {
  const url = `/tracks/${trackId}/like`;
  if (liked) await engagementApi.put(url);
  else await engagementApi.delete(url);
};

/** `playId` identifies one listen, so a repeated report is not counted again. */
export const recordPlay = async (
  trackId: number,
  playId: string,
): Promise<void> => {
  await engagementApi.post("/plays", { trackId, playId });
};

/** `GET /me/recently-played`: track ids, most recent first. */
export const getRecentlyPlayedIds = async (
  page = 0,
  size = 20,
): Promise<Page<number>> => {
  const { data } = await engagementApi.get<unknown>("/me/recently-played", {
    params: { page, size },
  });
  return ensurePage<number>(data);
};

/** `GET /me/likes`: ids of the caller's liked tracks, newest first. */
export const getLikedTrackIds = async (
  page = 0,
  size = 20,
): Promise<Page<number>> => {
  const { data } = await engagementApi.get<unknown>("/me/likes", {
    params: { page, size },
  });
  return ensurePage<number>(data);
};
