import { createContext } from "react";

/** Values that change many times a second, apart from the rest of the player. */
export interface PlayerMeter {
  currentTime: number;
  duration: number;
  volume: number;
}

const PlayerMeterContext = createContext<PlayerMeter | null>(null);

export default PlayerMeterContext;
