import { useState } from "react";
import { Link } from "react-router-dom";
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
  const [status, setStatus] = useState<TrackStatus | "">("");

  const tracks = usePagedQuery(
    ["my-tracks", user?.userId, status],
    (page) => getMyTracks(status, page),
    !!user,
  );

  if (!isReady) return <p className="p-4">Loading...</p>;
  if (!user) {
    return (
      <p className="p-4">
        <Link to="/login" className="underline">
          Log in
        </Link>{" "}
        to see your uploads.
      </p>
    );
  }

  return (
    <section className="max-w-6xl mx-auto px-4 py-5 flex flex-col gap-3">
      <div className="flex items-center justify-between gap-4 flex-wrap">
        <h1 className="text-2xl font-extrabold">My uploads</h1>
        <label className="flex items-center gap-2">
          <span className="font-semibold">Status</span>
          <select
            value={status}
            onChange={(e) => setStatus(e.currentTarget.value as TrackStatus | "")}
            className="border border-white/50 rounded-md p-2 bg-black"
          >
            {STATUSES.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
        </label>
      </div>

      {tracks.isLoading && <p>Loading...</p>}
      {tracks.isError && <p role="alert">Could not load your uploads.</p>}
      {tracks.isSuccess && tracks.items.length === 0 && (
        <p className="opacity-70">
          Nothing here yet.{" "}
          <Link to="/upload" className="underline">
            Upload a track
          </Link>
        </p>
      )}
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
