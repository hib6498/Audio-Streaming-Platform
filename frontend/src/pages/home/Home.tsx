import ArtistCard from "@/components/ArtistCard";
import AlbumCard from "@/components/AlbumCard";
import TrackCard from "@/components/TrackCard";
import LoadMoreButton from "@/components/LoadMoreButton";
import {
  CardRailSkeleton,
  SectionHeading,
  StateMessage,
  TrackListSkeleton,
} from "@/components/State";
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
    <div className="flex flex-col gap-12 py-2">
      <h1 className="sr-only">Home</h1>

      <section className="flex flex-col gap-4" aria-labelledby="home-playlists">
        <SectionHeading id="home-playlists">Playlists</SectionHeading>
        {playlists.isLoading && <CardRailSkeleton />}
        {playlists.isError && (
          <StateMessage tone="error" title="Could not load playlists">
            Check your connection and refresh the page.
          </StateMessage>
        )}
        {playlists.isSuccess && playlists.items.length === 0 && (
          <StateMessage icon="list" title="No playlists yet">
            Add a track to a new playlist from any track&apos;s menu.
          </StateMessage>
        )}
        <div className="rail -mx-2 flex items-start gap-3 overflow-x-auto px-2 pb-2">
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

      <section className="flex flex-col gap-4" aria-labelledby="home-artists">
        <SectionHeading id="home-artists">Artists</SectionHeading>
        {artists.isLoading && <CardRailSkeleton round />}
        {artists.isError && (
          <StateMessage tone="error" title="Could not load artists">
            Check your connection and refresh the page.
          </StateMessage>
        )}
        {artists.isSuccess && artists.items.length === 0 && (
          <StateMessage title="No artists yet">
            Artists show up once they have published a track.
          </StateMessage>
        )}
        <div className="rail -mx-2 flex items-start gap-2 overflow-x-auto px-2 pb-2">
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

      <section className="flex flex-col gap-4" aria-labelledby="home-tracks">
        <SectionHeading id="home-tracks">Recent tracks</SectionHeading>
        {tracks.isLoading && <TrackListSkeleton />}
        {tracks.isError && (
          <StateMessage tone="error" title="Could not load tracks">
            Check your connection and refresh the page.
          </StateMessage>
        )}
        {tracks.isSuccess && tracks.items.length === 0 && (
          <StateMessage title="No tracks yet">
            Tracks appear here as soon as someone uploads and publishes one.
          </StateMessage>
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
    </div>
  );
};

export default Home;
