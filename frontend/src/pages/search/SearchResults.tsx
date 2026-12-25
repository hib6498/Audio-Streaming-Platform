import { useSearchParams } from "react-router-dom";
import ArtistCard from "@/components/ArtistCard";
import LoadMoreButton from "@/components/LoadMoreButton";
import {
  CardRailSkeleton,
  SectionHeading,
  StateMessage,
  TrackListSkeleton,
} from "@/components/State";
import TrackCard from "@/components/TrackCard";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import usePagedQuery from "@/hooks/usePagedQuery";
import { searchArtists, searchTracks } from "@/services/searchService";
import {
  isSearchable,
  MAX_QUERY_LENGTH,
  MIN_QUERY_LENGTH,
  searchErrorMessage,
} from "@/utils/searchRules";

const SearchResults: React.FC = () => {
  const [params] = useSearchParams();
  const query = (params.get("q") ?? "").trim();
  const searchable = isSearchable(query);
  const { play } = useMusicPlayer();

  // Under "tracks", so that editing or deleting a track reloads these results too.
  const tracks = usePagedQuery(
    ["tracks", "search", query],
    (page) => searchTracks(query, page),
    searchable,
  );
  const artists = usePagedQuery(
    ["search-artists", query],
    (page) => searchArtists(query, page),
    searchable,
  );

  if (!searchable) {
    return (
      <StateMessage icon="search" title="Search songs and artists">
        Type {MIN_QUERY_LENGTH} to {MAX_QUERY_LENGTH} characters in the search box.
      </StateMessage>
    );
  }

  return (
    <div className="flex flex-col gap-12 py-2">
      <h1 className="break-words font-display text-3xl font-bold">
        Results for “{query}”
      </h1>

      <section className="flex flex-col gap-4" aria-labelledby="search-artists">
        <SectionHeading id="search-artists">Artists</SectionHeading>
        {artists.isLoading && <CardRailSkeleton round />}
        {artists.isError && (
          <StateMessage tone="error" title="Could not search artists">
            {searchErrorMessage(artists.error)}
          </StateMessage>
        )}
        {artists.isSuccess && artists.items.length === 0 && (
          <StateMessage title="No matching artists" />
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

      <section className="flex flex-col gap-4" aria-labelledby="search-songs">
        <SectionHeading id="search-songs">Songs</SectionHeading>
        {tracks.isLoading && <TrackListSkeleton />}
        {tracks.isError && (
          <StateMessage tone="error" title="Could not search songs">
            {searchErrorMessage(tracks.error)}
          </StateMessage>
        )}
        {tracks.isSuccess && tracks.items.length === 0 && (
          <StateMessage title="No matching songs" />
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

export default SearchResults;
