import { useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { resolveAudioUrl } from "@/api/urls";
import { messageFor } from "@/api/errors";
import { getPlaylist, getPlaylistTracks } from "@/services/playlistService";
import TrackCard from "@/components/TrackCard";
import LoadMoreButton from "@/components/LoadMoreButton";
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

  if (playlist.isLoading) return <p className="p-4">Loading...</p>;
  if (playlist.isError || !playlist.data) {
    return (
      <p role="alert" className="p-4">
        {messageFor(playlist.error, "Could not load this playlist.")}
      </p>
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
    <article className="max-w-6xl mx-auto px-4">
      <section className="relative flex items-center gap-12 px-5 py-8 overflow-hidden">
        <div
          className="absolute inset-0 z-0 bg-gray-800"
          style={{
            backgroundImage: `url(${artwork})`,
            backgroundSize: "cover",
            backgroundPosition: "center",
          }}
        >
          <div className="w-full h-full backdrop-blur-xl scale-110"></div>
        </div>
        <div className="absolute inset-0 bg-black/70 z-0"></div>
        <div className="relative z-10 flex items-center gap-12">
          <img
            src={artwork}
            alt=""
            className="size-44 border-white/20 border rounded-sm"
          />
          <div>
            <p className="px-3 bg-gray-950 mb-2 w-fit">Playlist</p>
            <h1 className="bg-gray-950 text-2xl font-bold w-fit px-3">
              {data.title}
            </h1>
            <p className="bg-gray-950 font-semibold opacity-85 px-3 w-fit">
              {data.owner.displayName}
            </p>
            {data.description && (
              <p className="bg-gray-950 opacity-85 px-3 w-fit max-w-prose">
                {data.description}
              </p>
            )}
          </div>
        </div>
      </section>

      <section className="my-4" aria-label="Tracks">
        {removeError && (
          <p role="alert" className="text-red-400 mb-2">
            {removeError}
          </p>
        )}
        {tracks.isLoading && <p>Loading...</p>}
        {tracks.isError && (
          <p role="alert">Could not load the tracks of this playlist.</p>
        )}
        {tracks.isSuccess && tracks.items.length === 0 && (
          <p className="opacity-70">This playlist has no tracks yet.</p>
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
        <div className="flex">
          <LoadMoreButton
            hasNextPage={tracks.hasNextPage}
            isFetching={tracks.isFetchingNextPage}
            onClick={() => void tracks.fetchNextPage()}
          />
        </div>
      </section>
    </article>
  );
};

export default Playlist;
