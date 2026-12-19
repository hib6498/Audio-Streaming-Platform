import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import { cn } from "@sglara/cn";
import ActionButton from "@/components/ActionButton";
import Icon from "@/components/Icon";
import { StateMessage, TrackListSkeleton } from "@/components/State";
import type { TrackStatus } from "@/api/types";
import { getMyTracks } from "@/services/trackService";
import TrackCard from "@/components/TrackCard";
import LoadMoreButton from "@/components/LoadMoreButton";
import usePagedQuery from "@/hooks/usePagedQuery";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import useAuth from "@/hooks/useAuth";

const STATUSES: { value: TrackStatus | ""; label: string }[] = [
  { value: "", label: "All" },
  { value: "DRAFT", label: "Waiting for the file" },
  { value: "ENCODING", label: "Processing" },
  { value: "READY", label: "Ready" },
  { value: "FAILED", label: "Failed" },
];

const MyUploads: React.FC = () => {
  const { user, isReady } = useAuth();
  const { play } = useMusicPlayer();
  const navigate = useNavigate();
  const [status, setStatus] = useState<TrackStatus | "">("");

  const tracks = usePagedQuery(
    ["my-tracks", user?.userId, status],
    (page) => getMyTracks(status, page),
    !!user,
  );

  if (!isReady) return <TrackListSkeleton />;
  if (!user) {
    return (
      <StateMessage
        title="Log in to see your uploads"
        className="mt-6"
        action={
          <Link to="/login" className="font-semibold text-accent underline underline-offset-4">
            Go to log in
          </Link>
        }
      />
    );
  }

  return (
    <section className="flex flex-col gap-5 py-2" aria-labelledby="uploads-heading">
      <div className="flex flex-wrap items-end justify-between gap-4">
        <h1 id="uploads-heading" className="font-display text-3xl font-extrabold sm:text-4xl">
          My uploads
        </h1>
        <ActionButton
          className="min-h-10 w-fit px-4"
          onClick={() => navigate("/upload")}
        >
          <Icon name="upload" className="size-4.5" />
          Upload a track
        </ActionButton>
      </div>

      <div role="group" aria-label="Filter by status" className="flex flex-wrap gap-2">
        {STATUSES.map((option) => (
          <button
            key={option.value}
            type="button"
            aria-pressed={status === option.value}
            onClick={() => setStatus(option.value)}
            className={cn(
              "min-h-10 rounded-full border px-4 text-sm font-semibold transition-colors",
              status === option.value
                ? "border-accent bg-accent-soft text-accent-strong"
                : "border-line-strong text-fg-muted hover:bg-hover hover:text-fg",
            )}
          >
            {option.label}
          </button>
        ))}
      </div>

      {tracks.isLoading && <TrackListSkeleton />}
      {tracks.isError && (
        <StateMessage tone="error" title="Could not load your uploads">
          Refresh the page to try again.
        </StateMessage>
      )}
      {tracks.isSuccess && tracks.items.length === 0 && (
        <StateMessage
          title={status ? "Nothing with this status" : "No uploads yet"}
          action={
            !status ? (
              <Link to="/upload" className="font-semibold text-accent underline underline-offset-4">
                Upload your first track
              </Link>
            ) : undefined
          }
        >
          {status
            ? "Try another filter to see the rest of your tracks."
            : "Tracks you upload will be listed here, whatever their status."}
        </StateMessage>
      )}
      <h2 className="sr-only">Your tracks</h2>
      <div className="flex flex-col">
        {tracks.items.map((track) => (
          <TrackCard
            key={track.trackId}
            track={track}
            playTrack={() => void play(track)}
          />
        ))}
      </div>
      <LoadMoreButton
        hasNextPage={tracks.hasNextPage}
        isFetching={tracks.isFetchingNextPage}
        onClick={() => void tracks.fetchNextPage()}
      />
    </section>
  );
};

export default MyUploads;
