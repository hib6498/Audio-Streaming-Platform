import { useEffect, useState } from "react";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import usePlayerMeter from "@/hooks/usePlayerMeter";
import { fillOf } from "./fillOf";

const fmt = (s: number) => {
  if (!Number.isFinite(s) || s < 0) return "0:00";
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${String(sec).padStart(2, "0")}`;
};

const SeekBar: React.FC<{ disabled: boolean }> = ({ disabled }) => {
  const { seek } = useMusicPlayer();
  const { currentTime, duration } = usePlayerMeter();
  const progress = duration ? (currentTime / duration) * 100 : 0;

  // While the slider is being dragged only the preview moves. The audio keeps
  // playing from where it was, and jumps once, when the drag ends.
  const [scrub, setScrub] = useState<number | null>(null);

  const commitScrub = () => {
    if (scrub === null) return;
    setScrub(null);
    seek((scrub / 100) * duration);
  };

  // A drag can end outside the slider, so listen on the window while one is active.
  useEffect(() => {
    if (scrub === null) return;
    window.addEventListener("pointerup", commitScrub);
    window.addEventListener("pointercancel", commitScrub);
    return () => {
      window.removeEventListener("pointerup", commitScrub);
      window.removeEventListener("pointercancel", commitScrub);
    };
  });

  const shownPercent = scrub ?? progress;
  const shownTime = scrub !== null ? (scrub / 100) * duration : currentTime;

  return (
    <div className="flex min-w-0 flex-1 items-center gap-2 max-md:absolute max-md:inset-x-0 max-md:top-0 max-md:-translate-y-1/2 max-md:px-0">
      <span className="w-10 shrink-0 text-right text-xs text-fg-muted max-md:hidden">
        {fmt(shownTime)}
      </span>
      <input
        type="range"
        min={0}
        max={100}
        step={0.1}
        aria-label="Seek"
        aria-valuetext={`${fmt(shownTime)} of ${fmt(duration)}`}
        value={shownPercent}
        disabled={disabled}
        style={fillOf(shownPercent)}
        onChange={(e) => setScrub(Number(e.target.value))}
        onKeyUp={commitScrub}
        onBlur={commitScrub}
        className="min-w-0 flex-1 max-md:h-3 max-md:[&::-webkit-slider-thumb]:opacity-0 max-md:focus-visible:[&::-webkit-slider-thumb]:opacity-100"
      />
      <span className="w-10 shrink-0 text-xs text-fg-muted max-md:hidden">
        {fmt(duration)}
      </span>
    </div>
  );
};

export default SeekBar;
