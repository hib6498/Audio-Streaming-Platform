import { useEffect } from "react";
import Icon from "@/components/Icon";
import useMusicPlayer from "@/hooks/useMusicPlayer";

const rowButton =
  "flex size-9 shrink-0 items-center justify-center rounded-full text-fg-muted transition-colors hover:bg-hover hover:text-fg disabled:opacity-30 disabled:hover:bg-transparent";

const QueuePanel: React.FC<{ onClose: () => void }> = ({ onClose }) => {
  const { upNext, playFromQueue, moveInQueue, removeFromQueue, clearQueue } =
    useMusicPlayer();

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === "Escape") onClose();
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [onClose]);

  return (
    <div
      role="dialog"
      aria-label="Play queue"
      className="absolute bottom-full right-2 z-50 mb-2 flex max-h-[60dvh] w-[min(26rem,calc(100vw-1rem))] flex-col gap-2 rounded-xl border border-line bg-raised p-3 shadow-pop animate-rise"
    >
      <div className="flex items-center justify-between gap-2">
        <h2 className="px-1 font-display text-lg font-bold">Up next</h2>
        <div className="flex items-center">
          {upNext.length > 0 && (
            <button
              type="button"
              onClick={clearQueue}
              className="rounded-full px-3 py-1.5 text-sm font-semibold text-fg-muted hover:bg-hover hover:text-fg"
            >
              Clear
            </button>
          )}
          <button type="button" onClick={onClose} aria-label="Close queue" className={rowButton}>
            <Icon name="close" className="size-4.5" />
          </button>
        </div>
      </div>
      {upNext.length === 0 ? (
        <p className="px-1 py-2 text-fg-muted">
          The queue is empty. Add tracks from a track&apos;s menu.
        </p>
      ) : (
        <ol aria-label="Up next" className="flex flex-col overflow-y-auto">
          {upNext.map(({ key, track }, index) => (
            <li key={key} className="flex items-center gap-1 rounded-lg hover:bg-hover">
              <button
                type="button"
                onClick={() => void playFromQueue(key)}
                className="min-w-0 flex-1 px-2 py-2 text-left"
              >
                <span className="block truncate font-semibold">{track.title}</span>
                <span className="block truncate text-sm text-fg-muted">
                  {track.owner.displayName}
                </span>
              </button>
              <button
                type="button"
                className={rowButton}
                disabled={index === 0}
                onClick={() => moveInQueue(key, -1)}
                aria-label={`Move ${track.title} up`}
              >
                <Icon name="up" className="size-4" />
              </button>
              <button
                type="button"
                className={rowButton}
                disabled={index === upNext.length - 1}
                onClick={() => moveInQueue(key, 1)}
                aria-label={`Move ${track.title} down`}
              >
                <Icon name="down" className="size-4" />
              </button>
              <button
                type="button"
                className={rowButton}
                onClick={() => removeFromQueue(key)}
                aria-label={`Remove ${track.title} from the queue`}
              >
                <Icon name="close" className="size-4" />
              </button>
            </li>
          ))}
        </ol>
      )}
    </div>
  );
};

export default QueuePanel;
