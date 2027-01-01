import { useCallback, useEffect, useMemo, useRef, useState, type ReactNode } from "react";
import type { Track } from "@/api/types";
import { messageFor } from "@/api/errors";
import { getTrackStreamUrl } from "@/services/trackService";
import { ENGAGEMENT_ENABLED } from "@/api/urls";
import { recordPlay } from "@/services/engagementService";
import { advance, newListen } from "./listen";
import MusicPlayerContext from "./MusicPlayerContext";
import PlayerMeterContext from "./PlayerMeterContext";
import { loadQueue, moved, newEntry, saveQueue, type QueueEntry } from "./queue";

const HISTORY_LIMIT = 50;
/** Past this point "previous" restarts the current track instead. */
const RESTART_AFTER_SECONDS = 3;

export const MusicPlayerProvider = ({ children }: { children: ReactNode }) => {
  // not useRef(new Audio()), which would construct another element on every render
  const [element] = useState(() => new Audio());
  const audioRef = useRef(element);
  const playingRef = useRef(false);
  const trackRef = useRef<Track | null>(null);
  /** When the current stream URL stops working (it lives about 20 minutes). */
  const expiresAtRef = useRef<number>(0);
  const retriedRef = useRef(false);
  const listenRef = useRef(newListen());
  const historyRef = useRef<Track[]>([]);
  /** Numbers each request to play, so that a slow one cannot overtake a later one. */
  const requestRef = useRef(0);
  const advanceRef = useRef<() => Promise<void>>(async () => undefined);

  const [track, setTrack] = useState<Track | null>(null);
  const [playing, setPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [volume, setVolumeState] = useState(1);
  const [error, setError] = useState<string | null>(null);
  const [upNext, setUpNext] = useState<QueueEntry[]>(loadQueue);
  const [hasPrevious, setHasPrevious] = useState(false);
  /** Read by handlers that outlive a render. */
  const queueRef = useRef(upNext);

  const markPlaying = useCallback((value: boolean) => {
    playingRef.current = value;
    setPlaying(value);
  }, []);

  const updateQueue = useCallback((queue: QueueEntry[]) => {
    queueRef.current = queue;
    setUpNext(queue);
    saveQueue(queue);
  }, []);

  /** Fetches a fresh URL for the current track and keeps the position. */
  const refreshStream = useCallback(async (resume: boolean) => {
    const current = trackRef.current;
    if (!current) return;
    const a = audioRef.current;
    const position = a.currentTime;
    const { url, expiresAt } = await getTrackStreamUrl(current.trackId);
    expiresAtRef.current = Date.parse(expiresAt);
    a.src = url;
    a.load();
    a.addEventListener(
      "loadedmetadata",
      () => {
        a.currentTime = position;
        if (resume) void a.play().catch(() => undefined);
      },
      { once: true },
    );
  }, []);

  useEffect(() => {
    const a = audioRef.current;

    const onPlay = () => markPlaying(true);
    const onPause = () => markPlaying(false);
    const onMeta = () => setDuration(a.duration);
    const onTime = () => {
      setCurrentTime(a.currentTime);
      const listen = listenRef.current;
      const current = trackRef.current;
      if (!current || !advance(listen, a.currentTime, a.duration, a.seeking)) return;
      // a lost play report must never disturb playback
      if (ENGAGEMENT_ENABLED) {
        recordPlay(current.trackId, listen.playId).catch(() => undefined);
      }
    };
    const onEnd = () => {
      markPlaying(false);
      setCurrentTime(0);
      // playing it again is another listen
      listenRef.current = newListen();
      void advanceRef.current();
    };
    const onError = () => {
      // Most likely the stream link expired: try once with a fresh one.
      if (!trackRef.current || retriedRef.current) {
        setError("Playback failed.");
        return;
      }
      retriedRef.current = true;
      refreshStream(true).catch((e) => setError(messageFor(e, "Playback failed.")));
    };

    a.addEventListener("play", onPlay);
    a.addEventListener("pause", onPause);
    a.addEventListener("loadedmetadata", onMeta);
    a.addEventListener("timeupdate", onTime);
    a.addEventListener("ended", onEnd);
    a.addEventListener("error", onError);

    return () => {
      a.removeEventListener("play", onPlay);
      a.removeEventListener("pause", onPause);
      a.removeEventListener("loadedmetadata", onMeta);
      a.removeEventListener("timeupdate", onTime);
      a.removeEventListener("ended", onEnd);
      a.removeEventListener("error", onError);
      a.pause();
    };
  }, [markPlaying, refreshStream]);

  /** False only if the track could not be fetched. */
  const start = useCallback(async (next: Track): Promise<boolean> => {
    const a = audioRef.current;
    const request = ++requestRef.current;
    setError(null);
    try {
      const { url, expiresAt } = await getTrackStreamUrl(next.trackId);
      if (request !== requestRef.current) return true;
      a.pause();
      a.src = url;
      a.load();
      trackRef.current = next;
      expiresAtRef.current = Date.parse(expiresAt);
      retriedRef.current = false;
      listenRef.current = newListen();
      setTrack(next);
      setCurrentTime(0);
      setDuration(0);
      markPlaying(false);
    } catch (e) {
      setError(messageFor(e, "Could not play this track."));
      return false;
    }
    await a.play().catch((e) => setError(messageFor(e, "Could not play this track.")));
    return true;
  }, [markPlaying]);

  const remember = useCallback((played: Track | null) => {
    if (!played) return;
    historyRef.current = [...historyRef.current, played].slice(-HISTORY_LIMIT);
    setHasPrevious(true);
  }, []);

  const play = useCallback(async (next: Track): Promise<void> => {
    const before = trackRef.current;
    if ((await start(next)) && before?.trackId !== next.trackId) remember(before);
  }, [remember, start]);

  const next = useCallback(async (): Promise<void> => {
    // entries that no longer play, such as deleted tracks, are passed over
    while (queueRef.current.length > 0) {
      const [first, ...rest] = queueRef.current;
      updateQueue(rest);
      const before = trackRef.current;
      if (await start(first.track)) {
        remember(before);
        return;
      }
    }
  }, [remember, start, updateQueue]);

  const previous = useCallback(async (): Promise<void> => {
    const a = audioRef.current;
    const earlier = historyRef.current.at(-1);
    if (!earlier || a.currentTime > RESTART_AFTER_SECONDS) {
      a.currentTime = 0;
      return;
    }
    const current = trackRef.current;
    historyRef.current = historyRef.current.slice(0, -1);
    setHasPrevious(historyRef.current.length > 0);
    // so that "next" returns to where the listener was
    if (current) updateQueue([newEntry(current), ...queueRef.current]);
    await start(earlier);
  }, [start, updateQueue]);

  const playFromQueue = useCallback(async (key: string): Promise<void> => {
    const entry = queueRef.current.find((queued) => queued.key === key);
    if (!entry) return;
    updateQueue(queueRef.current.filter((queued) => queued.key !== key));
    await play(entry.track);
  }, [play, updateQueue]);

  const addToQueue = useCallback(
    (queued: Track) => updateQueue([...queueRef.current, newEntry(queued)]),
    [updateQueue],
  );
  const queueNext = useCallback(
    (queued: Track) => updateQueue([newEntry(queued), ...queueRef.current]),
    [updateQueue],
  );
  const moveInQueue = useCallback(
    (key: string, offset: number) => updateQueue(moved(queueRef.current, key, offset)),
    [updateQueue],
  );
  const removeFromQueue = useCallback(
    (key: string) => updateQueue(queueRef.current.filter((queued) => queued.key !== key)),
    [updateQueue],
  );
  const clearQueue = useCallback(() => updateQueue([]), [updateQueue]);

  useEffect(() => {
    advanceRef.current = next;
  });

  const pause = useCallback(() => audioRef.current.pause(), []);

  const toggle = useCallback(() => {
    const a = audioRef.current;
    if (playingRef.current) return a.pause();
    setError(null);
    if (Date.now() >= expiresAtRef.current - 5_000 && trackRef.current) {
      refreshStream(true).catch((e) => setError(messageFor(e, "Playback failed.")));
      return;
    }
    a.play().catch(() => setError("Playback failed."));
  }, [refreshStream]);

  const seek = useCallback((seconds: number) => {
    audioRef.current.currentTime = seconds;
    setCurrentTime(seconds);
  }, []);

  const setVolume = useCallback((vol: number) => {
    audioRef.current.volume = vol;
    setVolumeState(vol);
  }, []);

  // most of the app reads this value, so it must not change as playback advances
  const player = useMemo(
    () => ({
      track,
      playing,
      error,
      play,
      pause,
      toggle,
      seek,
      setVolume,
      upNext,
      hasPrevious,
      next,
      previous,
      addToQueue,
      queueNext,
      moveInQueue,
      removeFromQueue,
      clearQueue,
      playFromQueue,
    }),
    [
      track,
      playing,
      error,
      play,
      pause,
      toggle,
      seek,
      setVolume,
      upNext,
      hasPrevious,
      next,
      previous,
      addToQueue,
      queueNext,
      moveInQueue,
      removeFromQueue,
      clearQueue,
      playFromQueue,
    ],
  );
  const meter = useMemo(
    () => ({ currentTime, duration, volume }),
    [currentTime, duration, volume],
  );

  return (
    <MusicPlayerContext.Provider value={player}>
      <PlayerMeterContext.Provider value={meter}>{children}</PlayerMeterContext.Provider>
    </MusicPlayerContext.Provider>
  );
};
