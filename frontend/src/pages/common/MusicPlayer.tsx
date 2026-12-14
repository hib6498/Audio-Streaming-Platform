import PlayIcon from "@/components/PlayIcon";
import PauseIcon from "@/components/PauseIcon";
import VolumeIcon from "@/components/VolumeIcon";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import expandIcon from "@/assets/fullscreen.svg";
import minimizeIcon from "@/assets/minimize.svg";
import { cn } from "@sglara/cn";
import { useState } from "react";
import { resolveAudioUrl } from "@/api/urls";

const fmt = (s: number) => {
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${String(sec).padStart(2, "0")}`;
};

export const MusicPlayer = () => {
  const [isFullscreen, setIsFullscreen] = useState<boolean>(false);
  const {
    track,
    playing,
    toggle,
    seek,
    currentTime,
    duration,
    volume,
    setVolume,
    error,
  } = useMusicPlayer();

  const current = track ?? null;

  const artistLabel = current
    ? current.owner.displayName +
      (current.featuredArtists.length
        ? " feat. " +
          current.featuredArtists.map((f) => f.displayName).join(", ")
        : "")
    : null;

  const artwork = resolveAudioUrl(current?.artworkUrl);
  const progress = duration ? (currentTime / duration) * 100 : 0;

  return (
    <div
      className={cn(
        "fixed flex flex-col w-full bottom-0",
        isFullscreen ? "h-full z-10" : "max-h-18",
      )}
    >
      {isFullscreen && (
        <div className="relative flex-1 justify-center items-center flex">
          <div className="bg-black absolute -z-1 h-full w-full"></div>
          <div className="z-5 w-lg size-fit rounded-md overflow-hidden border">
            {artwork ? (
              <img
                src={artwork}
                className="object-cover"
                alt={`Cover art for ${current?.title ?? "the current track"}`}
              />
            ) : (
              <div className="size-64 bg-gray-800 flex items-center justify-center text-gray-600">
                No track selected
              </div>
            )}
          </div>
        </div>
      )}
      <div className="relative h-18 shrink-0 border-t bg-black px-5">
        <div role="alert">
          {error && (
            <p className="absolute bottom-full left-5 bg-black text-red-400 text-sm px-3 py-1 border border-b-0 border-red-400/50 rounded-t-md">
              {error}
            </p>
          )}
        </div>
        <div className="max-w-6xl h-full gap-8 flex items-center justify-between mx-auto">
          <div className="flex gap-4 items-center">
            <div className="size-11 shrink-0 rounded-md overflow-hidden bg-white/20">
              {artwork ? (
                <img
                  src={artwork}
                  className="size-full object-cover"
                  alt=""
                />
              ) : (
                <div className="size-full flex items-center justify-center text-gray-600"></div>
              )}
            </div>

            <div className="max-w-36 w-fit min-w-0">
              {current ? (
                <>
                  <p className="text-[0.95em] font-medium truncate">
                    {current.title}
                  </p>
                  <p className="text-xs text-gray-400 truncate">
                    {artistLabel}
                  </p>
                </>
              ) : (
                <>
                  <div className="h-3.5 w-24 bg-white/20 rounded mb-1.5" />
                  <div className="h-3 w-16 bg-white/10 rounded" />
                </>
              )}
            </div>
          </div>

          <div className="flex gap-3 w-full max-w-lg">
            <button
              type="button"
              onClick={toggle}
              aria-label={playing ? "Pause" : "Play"}
              disabled={!current}
              className="size-10 rounded-full border flex items-center justify-center shrink-0 transition-colors disabled:opacity-30 disabled:cursor-not-allowed"
            >
              {playing ? <PauseIcon /> : <PlayIcon />}
            </button>

            <div className="flex flex-1 items-center gap-2 min-w-0">
              <span className="text-sm text-gray-400 w-8 text-right">
                {fmt(currentTime)}
              </span>
              <input
                type="range"
                min={0}
                max={100}
                step={0.1}
                aria-label="Seek"
                value={progress}
                disabled={!current}
                onChange={(e) =>
                  seek((Number(e.target.value) / 100) * duration)
                }
                className="flex-1 min-w-0 h-1 disabled:opacity-30 disabled:cursor-not-allowed"
              />
              <span className="text-sm text-gray-400 w-8">{fmt(duration)}</span>
            </div>
          </div>

          <div className="flex w-full max-w-50 lg:max-w-50 gap-3 shrink-0">
            <div className="flex items-center gap-2">
              <VolumeIcon />
              <input
                type="range"
                min={0}
                max={1}
                step={0.01}
                aria-label="Volume"
                value={volume}
                disabled={!current}
                onChange={(e) => setVolume(Number(e.target.value))}
                className="w-full h-1 disabled:opacity-30 disabled:cursor-not-allowed"
              />
            </div>
            <button
              type="button"
              onClick={() => setIsFullscreen((prev) => !prev)}
              aria-label={
                isFullscreen ? "Minimize music player" : "Fullscreen music player"
              }
              className="size-10 shrink-0 cursor-pointer rounded-full hover:bg-gray-600/20 focus-visible:outline-2 focus-visible:outline-accent"
            >
              <img
                className={cn("invert-100", isFullscreen ? "p-0.5" : "p-2")}
                src={isFullscreen ? minimizeIcon : expandIcon}
                alt=""
              />
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
