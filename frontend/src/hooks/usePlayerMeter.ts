import { useContext } from "react";
import PlayerMeterContext from "@/context/PlayerMeterContext";

const usePlayerMeter = () => {
  const meter = useContext(PlayerMeterContext);
  if (!meter) throw new Error("usePlayerMeter must be used within a MusicPlayerProvider");
  return meter;
};

export default usePlayerMeter;
