import type { Track } from "@/api/types";

/** The key tells apart two entries for the same track. */
export interface QueueEntry {
  key: string;
  track: Track;
}

const STORAGE_KEY = "ripple-queue";

export const newEntry = (track: Track): QueueEntry => ({
  key: `${track.trackId}-${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 8)}`,
  track,
});

const isEntry = (value: unknown): value is QueueEntry => {
  const entry = value as Partial<QueueEntry> | null;
  return typeof entry?.key === "string" && typeof entry.track?.trackId === "number";
};

// storage can be unavailable, full or hand-edited; the queue then starts empty
export const loadQueue = (): QueueEntry[] => {
  try {
    const stored: unknown = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "[]");
    return Array.isArray(stored) ? stored.filter(isEntry) : [];
  } catch {
    return [];
  }
};

export const saveQueue = (queue: QueueEntry[]): void => {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(queue));
  } catch {
    // the queue still works for this visit
  }
};

/** The queue with one entry moved by `offset` places; unchanged if that leaves the list. */
export const moved = (
  queue: QueueEntry[],
  key: string,
  offset: number,
): QueueEntry[] => {
  const from = queue.findIndex((entry) => entry.key === key);
  const to = from + offset;
  if (from < 0 || to < 0 || to >= queue.length) return queue;
  const result = [...queue];
  result.splice(to, 0, ...result.splice(from, 1));
  return result;
};
