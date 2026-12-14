import { useParams } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import usePagedQuery from "@/hooks/usePagedQuery";
import LoadMoreButton from "@/components/LoadMoreButton";
import { useRef, useState } from "react";
import type { PublicUser } from "@/api/types";
import { resolveAuthUrl } from "@/api/urls";
import Avatar from "@/components/Avatar";
import TrackCard from "@/components/TrackCard";
import { getTracksForUser } from "@/services/trackService";
import { getArtist } from "@/services/artistService";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import useAuth from "@/hooks/useAuth";
import Layover from "@/components/Layover";
import PhotoPreview from "./PhotoPreview";
import { isValidImageSize } from "@/utils/imageUtils";
import { type SelectedFile } from "./SelectedFile.type";
import { getPlaylistsForUser } from "@/services/playlistService";
import AlbumCard from "@/components/AlbumCard";
import DescriptionEditor from "@/components/DescriptionEditor";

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

  if (isUserLoading) return <p className="p-4">Loading...</p>;
  if (!user) return <p className="p-4">This artist could not be found.</p>;

  // After the owner saves a new avatar the logged-in user's URL carries a cache
  // buster, so show that one on the owner's own page.
  const shownUser =
    isOwner && loggedUser ? { ...user, avatarUrl: loggedUser.avatarUrl } : user;

  return (
    <div key={id} className="max-w-6xl mx-auto px-4">
      {isOwner && showLayover && imageSrc && (
        <Layover
          closeCallback={() => {
            setShowLayover(false);
            setImageSrc(null);
          }}
        >
          <div className="py-8 px-12 rounded-xl bg-black z-2 mx-auto">
            <PhotoPreview
              image={imageSrc}
              onUpdate={() => setShowLayover(false)}
            />
          </div>
        </Layover>
      )}

      <section>
        <div className="relative flex items-center gap-12 px-5 py-8 overflow-hidden">
          <div
            className="absolute inset-0 z-0"
            style={{
              backgroundImage: `url(${resolveAuthUrl(shownUser.avatarUrl)})`,
              backgroundSize: "cover",
              backgroundPosition: "center",
            }}
          >
            <div className="w-full h-full backdrop-blur-xl scale-110"></div>
          </div>
          <div className="absolute inset-0 bg-black/70 z-0"></div>
          <div className="relative z-10 flex items-center gap-12">
            <div className="relative w-fit group">
              <Avatar withHover={false} user={shownUser} size="large" />
              {isOwner && (
                <div className="flex opacity-0 group-hover:opacity-100 group-focus-within:opacity-100 duration-200 absolute inset-0 overflow-clip justify-center">
                  <div className="absolute opacity-40 z-1 bg-red-50 size-full rounded-full"></div>
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    aria-label="Choose a new profile picture"
                    name="avatar"
                    className="size-px col-fit"
                    onChange={selectImage}
                    ref={inputRef}
                  />
                  <button
                    onClick={() => {
                      inputRef.current?.click();
                      setShowLayover(true);
                    }}
                    className="bg-black z-2 h-fit mt-32 opacity-100 rounded-sm p-2 font-semibold hover:text-gray-500 cursor-pointer text-sm"
                  >
                    Update
                  </button>
                </div>
              )}
            </div>
            <div>
              <h1 className="bg-gray-950 text-2xl font-bold w-fit px-3">
                {user.displayName}
              </h1>
              {user.description && (
                <p className="bg-gray-950 opacity-85 px-3 w-fit max-w-prose">
                  {user.description}
                </p>
              )}
              {isOwner && <DescriptionEditor description={user.description} />}
            </div>
          </div>
        </div>
      </section>

      <section className="my-6 flex flex-col gap-2" aria-labelledby="artist-tracks">
        <h2 id="artist-tracks" className="text-2xl font-extrabold">
          Tracks
        </h2>
        {tracks.isLoading && <p>Loading...</p>}
        {tracks.isError && <p role="alert">Could not load tracks.</p>}
        {tracks.isSuccess && tracks.items.length === 0 && (
          <p className="opacity-50">No tracks yet.</p>
        )}
        <div className="flex flex-col w-full">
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
      <section className="my-6 flex flex-col gap-2" aria-labelledby="artist-playlists">
        <h2 id="artist-playlists" className="text-2xl font-extrabold">
          Playlists
        </h2>
        {playlists.isLoading && <p>Loading...</p>}
        {playlists.isError && <p role="alert">Could not load playlists.</p>}
        {playlists.isSuccess && playlists.items.length === 0 && (
          <p className="opacity-50">No playlists found</p>
        )}
        <div className="flex w-full gap-5 overflow-x-auto">
          {playlists.items.map((playlist) => (
            <AlbumCard key={playlist.playlistId} playlist={playlist} />
          ))}
        </div>
        <LoadMoreButton
          hasNextPage={playlists.hasNextPage}
          isFetching={playlists.isFetchingNextPage}
          onClick={() => void playlists.fetchNextPage()}
        />
      </section>
    </div>
  );
};

export default ArtistPage;
