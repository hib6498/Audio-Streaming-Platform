import { createContext } from "react";
import type { Track } from "@/api/types";
import type { QueueEntry } from "./queue";

interface MusicPlayerContextType {
  track: Track | null;
  playing: boolean;
  currentTime: number;
  duration: number;
  volume: number;
  /** Set when a stream URL could not be fetched or playback failed. */
  error: string | null;
  play: (track: Track) => Promise<void>;
  pause: () => void;
  toggle: () => void;
  seek: (seconds: number) => void;
  setVolume: (vol: number) => void;
  /** What plays after the current track, in order. */
  upNext: QueueEntry[];
  hasPrevious: boolean;
  next: () => Promise<void>;
  /** Restarts the track, or within its first seconds goes back to the one before. */
  previous: () => Promise<void>;
  addToQueue: (track: Track) => void;
  queueNext: (track: Track) => void;
  moveInQueue: (key: string, offset: number) => void;
  removeFromQueue: (key: string) => void;
  clearQueue: () => void;
  /** Plays a queued entry now and takes it out of the queue. */
  playFromQueue: (key: string) => Promise<void>;
}

const MusicPlayerContext = createContext<MusicPlayerContextType | null>(null);

export default MusicPlayerContext;
