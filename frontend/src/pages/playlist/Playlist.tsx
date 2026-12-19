import { Link, useNavigate, useParams } from "react-router-dom";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { resolveAudioUrl } from "@/api/urls";
import { messageFor } from "@/api/errors";
import {
  deletePlaylist,
  getPlaylist,
  getPlaylistTracks,
} from "@/services/playlistService";
import ConfirmDialog from "@/components/ConfirmDialog";
import PlaylistEditDialog from "@/components/PlaylistEditDialog";
import TrackCard from "@/components/TrackCard";
import LoadMoreButton from "@/components/LoadMoreButton";
import ActionButton from "@/components/ActionButton";
import Cover from "@/components/Cover";
import EntityHeader from "@/components/EntityHeader";
import FieldError from "@/components/FieldError";
import Icon from "@/components/Icon";
import { Skeleton, StateMessage, TrackListSkeleton } from "@/components/State";
import usePagedQuery from "@/hooks/usePagedQuery";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import useAuth from "@/hooks/useAuth";
import usePlaylists from "@/hooks/usePlaylists";

const Playlist: React.FC = () => {
  const { id } = useParams<{ id: string }>();
  const playlistId = Number(id);
  const { user } = useAuth();
  const { play } = useMusicPlayer();
  const { removeFromPlaylist } = usePlaylists();
  const [removeError, setRemoveError] = useState<string | null>(null);
  const [showEdit, setShowEdit] = useState(false);
  const [showDelete, setShowDelete] = useState(false);
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const playlist = useQuery({
    queryKey: ["playlist", playlistId],
    queryFn: () => getPlaylist(playlistId),
    enabled: Number.isInteger(playlistId),
    retry: false,
  });

  const tracks = usePagedQuery(
    ["playlist-tracks", playlistId],
    (page) => getPlaylistTracks(playlistId, page),
    playlist.isSuccess,
  );

  if (playlist.isLoading) {
    return (
      <div className="flex flex-col gap-6">
        <Skeleton className="h-64 rounded-3xl" />
        <TrackListSkeleton />
      </div>
    );
  }
  if (playlist.isError || !playlist.data) {
    return (
      <StateMessage tone="error" title="Could not open this playlist" className="mt-6">
        {messageFor(playlist.error, "Could not load this playlist.")}
      </StateMessage>
    );
  }

  const data = playlist.data;
  const artwork = resolveAudioUrl(data.artworkUrl);
  const isOwner = data.owner.userId === user?.userId;

  const remove = async (trackId: number) => {
    setRemoveError(null);
    try {
      await removeFromPlaylist(playlistId, trackId);
    } catch (error) {
      setRemoveError(messageFor(error, "Could not remove the track."));
    }
  };

  return (
    <article className="flex flex-col gap-6">
      <EntityHeader
        backdrop={artwork}
        media={
          <Cover
            src={artwork}
            className="size-44 shrink-0 shadow-pop sm:size-52"
          />
        }
        eyebrow="Playlist"
        title={data.title}
        subtitle={
          <Link
            to={`/user/${data.owner.userId}`}
            className="rounded-sm hover:text-fg hover:underline"
          >
            {data.owner.displayName}
          </Link>
        }
        description={data.description}
        actions={
          isOwner ? (
            <>
              <ActionButton
                variant="secondary"
                className="min-h-10 w-fit px-4"
                onClick={() => setShowEdit(true)}
              >
                <Icon name="edit" className="size-4" />
                Edit playlist
              </ActionButton>
              <ActionButton
                variant="ghost"
                className="min-h-10 w-fit px-4 text-danger hover:text-danger"
                onClick={() => setShowDelete(true)}
              >
                <Icon name="trash" className="size-4" />
                Delete playlist
              </ActionButton>
            </>
          ) : undefined
        }
      />

      {showEdit && (
        <PlaylistEditDialog playlist={data} onClose={() => setShowEdit(false)} />
      )}
      {showDelete && (
        <ConfirmDialog
          title="Delete playlist"
          message={`Delete "${data.title}"? The tracks themselves are not deleted.`}
          confirmLabel="Delete"
          onConfirm={async () => {
            await deletePlaylist(playlistId);
            await Promise.all(
              ["playlists", "playlists-of-user", "my-playlists"].map((key) =>
                queryClient.invalidateQueries({ queryKey: [key] }),
              ),
            );
            queryClient.removeQueries({ queryKey: ["playlist", playlistId] });
            navigate(user ? `/user/${user.userId}` : "/");
          }}
          onClose={() => setShowDelete(false)}
        />
      )}

      <section aria-labelledby="playlist-tracks-heading" className="flex flex-col gap-2">
        <h2 id="playlist-tracks-heading" className="sr-only">
          Tracks
        </h2>
        {removeError && <FieldError>{removeError}</FieldError>}
        {tracks.isLoading && <TrackListSkeleton rows={4} />}
        {tracks.isError && (
          <StateMessage tone="error" title="Could not load the tracks">
            Something went wrong while loading this playlist. Try again in a moment.
          </StateMessage>
        )}
        {tracks.isSuccess && tracks.items.length === 0 && (
          <StateMessage icon="list" title="This playlist is empty">
            {isOwner
              ? "Use the playlist button on any track to add it here."
              : "Nothing has been added yet."}
          </StateMessage>
        )}
        {tracks.items.map((track) => (
          <TrackCard
            key={track.trackId}
            track={track}
            playTrack={() => void play(track)}
            removeFromPlaylistCallback={
              isOwner ? () => remove(track.trackId) : undefined
            }
          />
        ))}
        <LoadMoreButton
          hasNextPage={tracks.hasNextPage}
          isFetching={tracks.isFetchingNextPage}
          onClick={() => void tracks.fetchNextPage()}
        />
      </section>
    </article>
  );
};

export default Playlist;
