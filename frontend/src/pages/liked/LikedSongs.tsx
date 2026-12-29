import { Link } from "react-router-dom";
import LoadMoreButton from "@/components/LoadMoreButton";
import { StateMessage, TrackListSkeleton } from "@/components/State";
import TrackCard from "@/components/TrackCard";
import useAuth from "@/hooks/useAuth";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import usePagedQuery from "@/hooks/usePagedQuery";
import { getLikedTrackIds } from "@/services/engagementService";
import { getTracksByIds } from "@/services/trackService";

/** The engagement service knows which tracks; the audio service knows what they are. */
const fetchLikedPage = async (page: number) => {
  const liked = await getLikedTrackIds(page);
  return { ...liked, items: await getTracksByIds(liked.items) };
};

const LikedSongs: React.FC = () => {
  const { user, isReady } = useAuth();
  const { play } = useMusicPlayer();
  const tracks = usePagedQuery(
    ["liked-tracks", user?.userId],
    fetchLikedPage,
    !!user,
  );

  if (!isReady) return <TrackListSkeleton />;
  if (!user) {
    return (
      <StateMessage
        title="Log in to see your liked songs"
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
    <section className="flex flex-col gap-5 py-2" aria-labelledby="liked-heading">
      <h1 id="liked-heading" className="font-display text-3xl font-extrabold sm:text-4xl">
        Liked songs
      </h1>
      {tracks.isLoading && <TrackListSkeleton />}
      {tracks.isError && (
        <StateMessage tone="error" title="Could not load your liked songs">
          Refresh the page to try again.
        </StateMessage>
      )}
      {tracks.isSuccess && tracks.items.length === 0 && (
        <StateMessage title="No liked songs yet">
          Tracks you like will be listed here.
        </StateMessage>
      )}
      <h2 className="sr-only">Your liked tracks</h2>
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

export default LikedSongs;
