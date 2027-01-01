import { useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import usePagedQuery from "@/hooks/usePagedQuery";
import LoadMoreButton from "@/components/LoadMoreButton";
import { useRef, useState } from "react";
import type { PublicUser } from "@/api/types";
import { resolveApiUrl } from "@/api/urls";
import Avatar from "@/components/Avatar";
import TrackCard from "@/components/TrackCard";
import { getTracksForUser } from "@/services/trackService";
import { getArtist } from "@/services/artistService";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import useAuth from "@/hooks/useAuth";
import Layover from "@/components/Layover";
import PhotoPreview from "./LazyPhotoPreview";
import { isValidImageSize } from "@/utils/imageUtils";
import { type SelectedFile } from "./SelectedFile.type";
import { getPlaylistsForUser } from "@/services/playlistService";
import AlbumCard from "@/components/AlbumCard";
import DescriptionEditor from "@/components/DescriptionEditor";
import EntityHeader from "@/components/EntityHeader";
import Icon from "@/components/Icon";
import {
  CardRailSkeleton,
  SectionHeading,
  Skeleton,
  StateMessage,
  TrackListSkeleton,
} from "@/components/State";

const MIN_DIMENSION = 200;

const ArtistPage: React.FC = () => {
  const { id } = useParams<{ id: string }>();
  const { play } = useMusicPlayer();
  const { user: loggedUser } = useAuth();
  const isOwner = Number(id) === loggedUser?.userId;

  const [showLayover, setShowLayover] = useState(false);
  const [imageSrc, setImageSrc] = useState<SelectedFile | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);

  const userId = Number(id);

  const { data: user, isLoading: isUserLoading } = useQuery<PublicUser>({
    queryKey: ["artist", userId],
    queryFn: () => getArtist(userId),
    retry: false,
  });

  const tracks = usePagedQuery(["tracks-for-user", userId], (page) =>
    getTracksForUser(userId, page),
  );

  const playlists = usePagedQuery(["playlists-of-user", userId], (page) =>
    getPlaylistsForUser(userId, page),
  );

  const selectImage: React.ChangeEventHandler<HTMLInputElement> = (event) => {
    const file = event.target.files?.[0];
    if (!file) return;

    const reader = new FileReader();
    reader.addEventListener("load", () => {
      const imageElement = new Image();
      const imageUrl = reader.result?.toString() || "";
      imageElement.src = imageUrl;

      imageElement.addEventListener("load", (e: Event) => {
        const { naturalWidth, naturalHeight } =
          e.currentTarget as HTMLImageElement;
        if (isValidImageSize(naturalWidth, naturalHeight, MIN_DIMENSION)) {
          console.log("insufficient image size");
          setImageSrc(null);
        } else {
          setImageSrc({ src: imageUrl, name: file.name });
        }
      });
    });
    reader.readAsDataURL(file);
  };

  if (isUserLoading) {
    return (
      <div className="flex flex-col gap-6">
        <Skeleton className="h-64 rounded-3xl" />
        <TrackListSkeleton rows={4} />
      </div>
    );
  }
  if (!user) {
    return (
      <StateMessage tone="error" title="Artist not found" className="mt-6">
        This artist could not be found. They may have been removed.
      </StateMessage>
    );
  }

  // After the owner saves a new avatar the logged-in user's URL carries a cache
  // buster, so show that one on the owner's own page.
  const shownUser =
    isOwner && loggedUser ? { ...user, avatarUrl: loggedUser.avatarUrl } : user;

  return (
    <div key={id} className="flex flex-col gap-10">
      {isOwner && showLayover && imageSrc && (
        <Layover
          closeCallback={() => {
            setShowLayover(false);
            setImageSrc(null);
          }}
        >
          <div className="w-full max-w-lg rounded-2xl border border-line bg-panel p-5 shadow-pop sm:p-8">
            <PhotoPreview
              image={imageSrc}
              onUpdate={() => setShowLayover(false)}
            />
          </div>
        </Layover>
      )}

      <EntityHeader
        backdrop={resolveApiUrl(shownUser.avatarUrl)}
        media={
          isOwner ? (
            <div className="group relative w-fit shrink-0">
      <Avatar withHover={false} user={shownUser} size="large" />
      <div className="absolute inset-0 flex items-end justify-center rounded-full bg-canvas/55 pb-3 opacity-0 transition-opacity group-focus-within:opacity-100 group-hover:opacity-100 pointer-coarse:opacity-100">
        <input
          type="file"
          accept="image/jpeg,image/png,image/webp"
          aria-label="Choose a new profile picture"
          name="avatar"
          className="sr-only"
          onChange={selectImage}
          ref={inputRef}
        />
        <button
          type="button"
          onClick={() => {
            inputRef.current?.click();
            setShowLayover(true);
          }}
          className="inline-flex items-center gap-1.5 rounded-full bg-panel px-3 py-1.5 text-sm font-semibold transition-colors hover:bg-hover"
        >
          <Icon name="camera" className="size-4" />
          Change
        </button>
      </div>
    </div>
          ) : (
            <Avatar withHover={false} user={shownUser} size="large" />
          )
        }
        eyebrow="Artist"
        title={user.displayName}
        description={user.description}
        actions={
          isOwner ? <DescriptionEditor description={user.description} /> : undefined
        }
      />

      <section className="flex flex-col gap-4" aria-labelledby="artist-tracks">
        <SectionHeading id="artist-tracks">Tracks</SectionHeading>
        {tracks.isLoading && <TrackListSkeleton rows={4} />}
        {tracks.isError && (
          <StateMessage tone="error" title="Could not load tracks">
            Refresh the page to try again.
          </StateMessage>
        )}
        {tracks.isSuccess && tracks.items.length === 0 && (
          <StateMessage title="No tracks yet">
            {isOwner
              ? "Upload your first track and it will show up here."
              : "This artist has not published anything yet."}
          </StateMessage>
        )}
        <div className="flex w-full flex-col">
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

      <section className="flex flex-col gap-4" aria-labelledby="artist-playlists">
        <SectionHeading id="artist-playlists">Playlists</SectionHeading>
        {playlists.isLoading && <CardRailSkeleton />}
        {playlists.isError && (
          <StateMessage tone="error" title="Could not load playlists">
            Refresh the page to try again.
          </StateMessage>
        )}
        {playlists.isSuccess && playlists.items.length === 0 && (
          <StateMessage icon="list" title="No playlists yet">
            Playlists created by this user will appear here.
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
    </div>
  );
};

export default ArtistPage;
