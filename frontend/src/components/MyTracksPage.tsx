import { Link } from "react-router-dom";
import type { Page } from "@/api/types";
import useAuth from "@/hooks/useAuth";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import usePagedQuery from "@/hooks/usePagedQuery";
import { getTracksByIds } from "@/services/trackService";
import LoadMoreButton from "./LoadMoreButton";
import { StateMessage, TrackListSkeleton } from "./State";
import TrackCard from "./TrackCard";

interface MyTracksPageProps {
  title: string;
  queryKey: string;
  /** The engagement service knows which tracks; the audio service knows what they are. */
  fetchIds: (page: number) => Promise<Page<number>>;
  loginPrompt: string;
  errorTitle: string;
  emptyTitle: string;
  emptyText: string;
}

const MyTracksPage: React.FC<MyTracksPageProps> = ({
  title,
  queryKey,
  fetchIds,
  loginPrompt,
  errorTitle,
  emptyTitle,
  emptyText,
}) => {
  const { user, isReady } = useAuth();
  const { play } = useMusicPlayer();
  const tracks = usePagedQuery(
    [queryKey, user?.userId],
    async (page: number) => {
      const ids = await fetchIds(page);
      return { ...ids, items: await getTracksByIds(ids.items) };
    },
    !!user,
  );

  if (!isReady) return <TrackListSkeleton />;
  if (!user) {
    return (
      <StateMessage
        title={loginPrompt}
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
    <section className="flex flex-col gap-5 py-2" aria-labelledby="my-tracks-heading">
      <h1 id="my-tracks-heading" className="font-display text-3xl font-extrabold sm:text-4xl">
        {title}
      </h1>
      {tracks.isLoading && <TrackListSkeleton />}
      {tracks.isError && (
        <StateMessage tone="error" title={errorTitle}>
          Refresh the page to try again.
        </StateMessage>
      )}
      {tracks.isSuccess && tracks.items.length === 0 && (
        <StateMessage title={emptyTitle}>{emptyText}</StateMessage>
      )}
      <h2 className="sr-only">Tracks</h2>
      <div className="flex flex-col">
        {tracks.items.map((track) => (
          <TrackCard key={track.trackId} track={track} playTrack={() => void play(track)} />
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

export default MyTracksPage;
