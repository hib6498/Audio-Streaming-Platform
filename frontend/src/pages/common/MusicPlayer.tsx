import type { CSSProperties } from "react";
import { useCallback, useEffect, useState } from "react";
import { cn } from "@sglara/cn";
import Cover from "@/components/Cover";
import Icon from "@/components/Icon";
import FieldError from "@/components/FieldError";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import QueuePanel from "./QueuePanel";
import { resolveAudioUrl } from "@/api/urls";

const fmt = (s: number) => {
  if (!Number.isFinite(s) || s < 0) return "0:00";
  const m = Math.floor(s / 60);
  const sec = Math.floor(s % 60);
  return `${m}:${String(sec).padStart(2, "0")}`;
};

const skipButton =
  "flex size-9 shrink-0 items-center justify-center rounded-full text-fg-muted transition-colors hover:bg-hover hover:text-fg disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:bg-transparent";

const fillOf = (percent: number): CSSProperties =>
  ({ "--fill": `${Math.min(100, Math.max(0, percent))}%` }) as CSSProperties;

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
    upNext,
    hasPrevious,
    next,
    previous,
  } = useMusicPlayer();
  const [showQueue, setShowQueue] = useState(false);
  const closeQueue = useCallback(() => setShowQueue(false), []);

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
    <section
      aria-label="Music player"
      className={cn(
        "fixed inset-x-0 bottom-0 z-40 flex flex-col",
        isFullscreen && "top-0",
      )}
    >
      {isFullscreen && (
        <div className="relative isolate flex flex-1 flex-col items-center justify-center gap-6 overflow-hidden px-6 py-8">
          <div
            aria-hidden="true"
            className="absolute inset-0 -z-20 scale-125 bg-raised bg-cover bg-center blur-3xl"
            style={artwork ? { backgroundImage: `url(${artwork})` } : undefined}
          />
          <div
            aria-hidden="true"
            className="absolute inset-0 -z-10 bg-canvas/80"
          />
          <Cover
            src={artwork}
            className="w-[min(78vw,26rem,50dvh)] shadow-pop"
          />
          <div className="max-w-xl text-center">
            {current ? (
              <>
                <p className="font-display text-2xl font-extrabold sm:text-4xl">
                  {current.title}
                </p>
                <p className="mt-1 text-lg text-fg-muted">{artistLabel}</p>
              </>
            ) : (
              <p className="text-lg text-fg-muted">
                Nothing is playing. Pick a track to start listening.
              </p>
            )}
          </div>
        </div>
      )}

      <div className="relative h-20 shrink-0 border-t border-line bg-panel/95 backdrop-blur-xl">
        {showQueue && <QueuePanel onClose={closeQueue} />}
        {error && (
          <div role="alert" className="absolute bottom-full left-4 right-4 mb-2">
            <FieldError className="w-fit rounded-lg border border-danger/40 bg-panel px-3 py-2">
              {error}
            </FieldError>
          </div>
        )}
        <div className="mx-auto grid h-full max-w-6xl grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-3 px-4 sm:px-6 md:grid-cols-[minmax(0,1fr)_minmax(0,2fr)_minmax(0,1fr)] md:gap-6">
          {/* Now playing */}
          <div className="flex min-w-0 items-center gap-3">
            <Cover src={artwork} className="size-12 shrink-0 rounded-lg" />
            <div className="min-w-0">
              {current ? (
                <>
                  <p className="truncate font-semibold">{current.title}</p>
                  <p className="truncate text-sm text-fg-muted">{artistLabel}</p>
                </>
              ) : (
                <>
                  <p className="truncate font-semibold text-fg-muted">
                    Nothing playing
                  </p>
                  <p className="truncate text-sm text-fg-subtle">
                    Choose a track to begin
                  </p>
                </>
              )}
            </div>
          </div>

          {/* Transport */}
          <div className="flex min-w-0 items-center gap-1 sm:gap-2 md:order-none">
            <button
              type="button"
              onClick={() => void previous()}
              aria-label="Previous track"
              disabled={!current && !hasPrevious}
              // narrow screens keep the room for the title; full screen has space for it
              className={cn(skipButton, !isFullscreen && "max-sm:hidden")}
            >
              <Icon name="previous" className="size-5" />
            </button>
            <button
              type="button"
              onClick={toggle}
              aria-label={playing ? "Pause" : "Play"}
              disabled={!current}
              className="flex size-11 shrink-0 items-center justify-center rounded-full bg-fg text-canvas transition-transform hover:scale-105 active:scale-95 disabled:cursor-not-allowed disabled:opacity-40 disabled:hover:scale-100"
            >
              <Icon name={playing ? "pause" : "play"} className="size-5" />
            </button>

            <button
              type="button"
              onClick={() => void next()}
              aria-label="Next track"
              disabled={upNext.length === 0}
              className={skipButton}
            >
              <Icon name="next" className="size-5" />
            </button>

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
                disabled={!current}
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
          </div>

          {/* Volume and view */}
          <div className="flex items-center justify-end gap-1 sm:gap-2">
            <button
              type="button"
              onClick={() => setShowQueue((open) => !open)}
              aria-label="Queue"
              aria-expanded={showQueue}
              className="flex h-10 min-w-10 shrink-0 items-center justify-center gap-1 rounded-full px-2 text-sm text-fg-muted transition-colors hover:bg-hover hover:text-fg"
            >
              <Icon name="queue" />
              {upNext.length > 0 && <span aria-hidden="true">{upNext.length}</span>}
            </button>
            <div className="hidden items-center gap-2 md:flex">
              <Icon name="volume" className="text-fg-muted" />
              <input
                type="range"
                min={0}
                max={1}
                step={0.01}
                aria-label="Volume"
                value={volume}
                disabled={!current}
                style={fillOf(volume * 100)}
                onChange={(e) => setVolume(Number(e.target.value))}
                className="w-24"
              />
            </div>
            <button
              type="button"
              onClick={() => setIsFullscreen((prev) => !prev)}
              aria-label={
                isFullscreen ? "Minimize music player" : "Fullscreen music player"
              }
              aria-pressed={isFullscreen}
              className="flex size-10 shrink-0 items-center justify-center rounded-full text-fg-muted transition-colors hover:bg-hover hover:text-fg"
            >
              <Icon name={isFullscreen ? "minimize" : "expand"} />
            </button>
          </div>
        </div>
      </div>
    </section>
  );
};
