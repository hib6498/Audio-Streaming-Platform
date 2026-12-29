import { useRef, useState, useEffect, type ReactNode } from "react";
import type { Track } from "@/api/types";
import { messageFor } from "@/api/errors";
import { getTrackStreamUrl } from "@/services/trackService";
import { ENGAGEMENT_BASE_URL } from "@/api/urls";
import { recordPlay } from "@/services/engagementService";
import { advance, newListen } from "./listen";
import MusicPlayerContext from "./MusicPlayerContext";

export const MusicPlayerProvider = ({ children }: { children: ReactNode }) => {
  const audioRef = useRef<HTMLAudioElement>(new Audio());
  const trackRef = useRef<Track | null>(null);
  /** When the current stream URL stops working (it lives about 20 minutes). */
  const expiresAtRef = useRef<number>(0);
  const retriedRef = useRef(false);
  const listenRef = useRef(newListen());

  const [track, setTrack] = useState<Track | null>(null);
  const [playing, setPlaying] = useState(false);
  const [currentTime, setCurrentTime] = useState(0);
  const [duration, setDuration] = useState(0);
  const [volume, setVolumeState] = useState(1);
  const [error, setError] = useState<string | null>(null);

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

  const play = async (next: Track): Promise<void> => {
    const a = audioRef.current;
    setError(null);
    try {
      const { url, expiresAt } = await getTrackStreamUrl(next.trackId);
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
      await a.play();
    } catch (e) {
      setError(messageFor(e, "Could not play this track."));
    }
  };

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
      }}
    >
      {children}
    </MusicPlayerContext.Provider>
  );
};
