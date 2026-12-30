import { useRef, useState, useEffect, type ReactNode } from "react";
import type { Track } from "@/api/types";
import { messageFor } from "@/api/errors";
import { getTrackStreamUrl } from "@/services/trackService";
import { ENGAGEMENT_BASE_URL } from "@/api/urls";
import { recordPlay } from "@/services/engagementService";
import { advance, newListen } from "./listen";
import MusicPlayerContext from "./MusicPlayerContext";
import { loadQueue, moved, newEntry, saveQueue, type QueueEntry } from "./queue";

const HISTORY_LIMIT = 50;
/** Past this point "previous" restarts the current track instead. */
const RESTART_AFTER_SECONDS = 3;

export const MusicPlayerProvider = ({ children }: { children: ReactNode }) => {
  const audioRef = useRef<HTMLAudioElement>(new Audio());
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

  const updateQueue = (queue: QueueEntry[]) => {
    queueRef.current = queue;
    setUpNext(queue);
    saveQueue(queue);
  };

  /** Fetches a fresh URL for the current track and keeps the position. */
  const refreshStream = async (resume: boolean) => {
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
  };

  useEffect(() => {
    const a = audioRef.current;

    const onPlay = () => setPlaying(true);
    const onPause = () => setPlaying(false);
    const onMeta = () => setDuration(a.duration);
    const onTime = () => {
      setCurrentTime(a.currentTime);
      const listen = listenRef.current;
      const current = trackRef.current;
      if (!current || !advance(listen, a.currentTime, a.duration, a.seeking)) return;
      // a lost play report must never disturb playback
      if (ENGAGEMENT_BASE_URL) {
        recordPlay(current.trackId, listen.playId).catch(() => undefined);
      }
    };
    const onEnd = () => {
      setPlaying(false);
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
    // refreshStream only reads refs and the stable audio element.
  }, []);

  /** False only if the track could not be fetched. */
  const start = async (next: Track): Promise<boolean> => {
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
      setPlaying(false);
    } catch (e) {
      setError(messageFor(e, "Could not play this track."));
      return false;
    }
    await a.play().catch((e) => setError(messageFor(e, "Could not play this track.")));
    return true;
  };

  const remember = (played: Track | null) => {
    if (!played) return;
    historyRef.current = [...historyRef.current, played].slice(-HISTORY_LIMIT);
    setHasPrevious(true);
  };

  const play = async (next: Track): Promise<void> => {
    const before = trackRef.current;
    if ((await start(next)) && before?.trackId !== next.trackId) remember(before);
  };

  const next = async (): Promise<void> => {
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
  };

  const previous = async (): Promise<void> => {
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
  };

  const playFromQueue = async (key: string): Promise<void> => {
    const entry = queueRef.current.find((queued) => queued.key === key);
    if (!entry) return;
    updateQueue(queueRef.current.filter((queued) => queued.key !== key));
    await play(entry.track);
  };

  const addToQueue = (queued: Track) =>
    updateQueue([...queueRef.current, newEntry(queued)]);
  const queueNext = (queued: Track) =>
    updateQueue([newEntry(queued), ...queueRef.current]);
  const moveInQueue = (key: string, offset: number) =>
    updateQueue(moved(queueRef.current, key, offset));
  const removeFromQueue = (key: string) =>
    updateQueue(queueRef.current.filter((queued) => queued.key !== key));
  const clearQueue = () => updateQueue([]);

  useEffect(() => {
    advanceRef.current = next;
  });

  const pause = () => audioRef.current.pause();

  const toggle = () => {
    const a = audioRef.current;
    if (playing) return a.pause();
    setError(null);
    if (Date.now() >= expiresAtRef.current - 5_000 && trackRef.current) {
      refreshStream(true).catch((e) => setError(messageFor(e, "Playback failed.")));
      return;
    }
    a.play().catch(() => setError("Playback failed."));
  };

  const seek = (seconds: number) => {
    audioRef.current.currentTime = seconds;
    setCurrentTime(seconds);
  };

  const setVolume = (vol: number) => {
    audioRef.current.volume = vol;
    setVolumeState(vol);
  };

  return (
    <MusicPlayerContext.Provider
      value={{
        track,
        playing,
        currentTime,
        duration,
        volume,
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
      }}
    >
      {children}
    </MusicPlayerContext.Provider>
  );
};
