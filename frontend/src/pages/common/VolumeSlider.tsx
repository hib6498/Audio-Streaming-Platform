import Icon from "@/components/Icon";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import usePlayerMeter from "@/hooks/usePlayerMeter";
import { fillOf } from "./fillOf";

const VolumeSlider: React.FC<{ disabled: boolean }> = ({ disabled }) => {
  const { setVolume } = useMusicPlayer();
  const { volume } = usePlayerMeter();

  return (
    <div className="hidden items-center gap-2 md:flex">
      <Icon name="volume" className="text-fg-muted" />
      <input
        type="range"
        min={0}
        max={1}
        step={0.01}
        aria-label="Volume"
        value={volume}
        disabled={disabled}
        style={fillOf(volume * 100)}
        onChange={(e) => setVolume(Number(e.target.value))}
        className="w-24"
      />
    </div>
  );
};

export default VolumeSlider;
