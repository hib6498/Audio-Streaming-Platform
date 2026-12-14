import { createContext } from "react";
import type { Track } from "@/api/types";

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
}

const MusicPlayerContext = createContext<MusicPlayerContextType | null>(null);

export default MusicPlayerContext;
