import ArtistCard from "@/components/ArtistCard";
import AlbumCard from "@/components/AlbumCard";
import TrackCard from "@/components/TrackCard";
import LoadMoreButton from "@/components/LoadMoreButton";
import usePagedQuery from "@/hooks/usePagedQuery";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import { getArtists } from "@/services/artistService";
import { getTracks } from "@/services/trackService";
import { getPlaylists } from "@/services/playlistService";

const Home: React.FC = () => {
  const { play } = useMusicPlayer();

  const playlists = usePagedQuery(["playlists"], (page) => getPlaylists(page));
  const artists = usePagedQuery(["artists"], (page) => getArtists(page));
  const tracks = usePagedQuery(["tracks"], (page) => getTracks(page));

  return (
    <section className="py-5 px-8 flex flex-col gap-8 max-w-6xl mx-auto">
      <section className="flex flex-col gap-3" aria-labelledby="home-playlists">
        <h2 id="home-playlists" className="text-2xl font-extrabold">
          Playlists
        </h2>
        <div className="w-full h-fit flex gap-5 py-1 items-center px-1 overflow-x-auto">
          {playlists.isLoading && <p>Loading...</p>}
          {playlists.isError && <p role="alert">Could not load playlists.</p>}
          {playlists.isSuccess && playlists.items.length === 0 && (
            <p className="opacity-70">No playlists yet.</p>
          )}
          {playlists.items.map((playlist) => (
            <AlbumCard key={playlist.playlistId} playlist={playlist} />
          ))}
          <LoadMoreButton
            hasNextPage={playlists.hasNextPage}
            isFetching={playlists.isFetchingNextPage}
            onClick={() => void playlists.fetchNextPage()}
          />
        </div>
      </section>

      <section className="flex flex-col gap-3" aria-labelledby="home-artists">
        <h2 id="home-artists" className="text-2xl font-extrabold">
          Artists
        </h2>
        <div className="w-full h-fit flex gap-5 py-1 items-center px-1 overflow-x-auto">
          {artists.isLoading && <p>Loading...</p>}
          {artists.isError && <p role="alert">Could not load artists.</p>}
          {artists.isSuccess && artists.items.length === 0 && (
            <p className="opacity-70">No artists yet.</p>
          )}
          {artists.items.map((user) => (
            <ArtistCard key={user.userId} user={user} />
          ))}
          <LoadMoreButton
            hasNextPage={artists.hasNextPage}
            isFetching={artists.isFetchingNextPage}
            onClick={() => void artists.fetchNextPage()}
          />
        </div>
      </section>

      <section className="flex flex-col gap-1" aria-labelledby="home-tracks">
        <h2 id="home-tracks" className="text-2xl font-extrabold">
          Recent tracks
        </h2>
        <div className="w-full h-fit flex flex-col">
          {tracks.isLoading && <p>Loading...</p>}
          {tracks.isError && <p role="alert">Could not load tracks.</p>}
          {tracks.isSuccess && tracks.items.length === 0 && (
            <p className="opacity-70">No tracks yet.</p>
          )}
          {tracks.items.map((track) => (
            <TrackCard
              key={track.trackId}
              track={track}
              playTrack={() => void play(track)}
            />
          ))}
          <LoadMoreButton
            hasNextPage={tracks.hasNextPage}
            isFetching={tracks.isFetchingNextPage}
            onClick={() => void tracks.fetchNextPage()}
          />
        </div>
      </section>
    </section>
  );
};

export default Home;
