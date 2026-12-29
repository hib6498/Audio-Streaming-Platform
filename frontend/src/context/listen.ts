/** Follows how much of one listen was actually heard, to decide when it counts as a play. */
export interface Listen {
  playId: string;
  heard: number;
  position: number;
  reported: boolean;
}

const newPlayId = (): string =>
  // randomUUID is missing on pages served over plain HTTP from another host
  crypto.randomUUID?.() ??
  "10000000-1000-4000-8000-100000000000".replace(/[018]/g, (c) =>
    (
      Number(c) ^
      (crypto.getRandomValues(new Uint8Array(1))[0] & (15 >> (Number(c) / 4)))
    ).toString(16),
  );

export const newListen = (): Listen => ({
  playId: newPlayId(),
  heard: 0,
  position: 0,
  reported: false,
});

/** 30 seconds, or half of a track shorter than a minute. */
const threshold = (duration: number) => (duration < 60 ? duration / 2 : 30);

/**
 * Notes where playback has got to. True exactly once, when enough has been heard;
 * jumps made by seeking are not counted as listening.
 */
export const advance = (
  listen: Listen,
  position: number,
  duration: number,
  seeking: boolean,
): boolean => {
  const step = position - listen.position;
  listen.position = position;
  if (!seeking && step > 0 && step < 2) listen.heard += step;
  if (listen.reported || !(duration > 0) || listen.heard < threshold(duration)) {
    return false;
  }
  listen.reported = true;
  return true;
};
