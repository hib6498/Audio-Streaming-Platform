import { Fragment, useState } from "react";
import { Link } from "react-router-dom";
import type { Track, UserRef } from "@/api/types";
import { resolveAudioUrl } from "@/api/urls";
import { messageFor } from "@/api/errors";
import AddToPlaylistButton from "./AddToPlaylistButton";
import DropdownMenu from "./DropdownMenu";
import usePlaylists from "@/hooks/usePlaylists";
import useAuth from "@/hooks/useAuth";
import Input from "./Input";
import ConfirmDialog from "./ConfirmDialog";
import TrackEditDialog from "./TrackEditDialog";
import useRefreshTrackLists from "@/hooks/useRefreshTrackLists";
import { deleteTrack } from "@/services/trackService";
import tickSvg from "@/assets/tick.svg";
import { cn } from "@sglara/cn";

const UserRedirectLink: React.FC<{ user: UserRef }> = ({ user }) => (
  <Link
    to={`/user/${user.userId}`}
    className="text-white opacity-60 hover:underline hover:opacity-100 focus-visible:opacity-100"
  >
    {user.displayName}
  </Link>
);

interface PlaylistOptionProps extends React.ButtonHTMLAttributes<HTMLButtonElement> {
  name: string;
  prefix?: string;
  showHover?: boolean;
  children?: React.ReactNode;
}

const PlaylistOption: React.FC<PlaylistOptionProps> = ({
  name,
  className,
  showHover = true,
  prefix = "",
  children,
  ...props
}) => {
  return (
    <button
      type="button"
      className={cn(
        "duration-200 rounded-sm cursor-pointer w-full py-2.5 px-2 flex items-center gap-1",
        showHover && "hover:bg-white/15",
        className,
      )}
      {...props}
    >
      {children ?? (
        <>
          <span className="font-light text-xl h-fit leading-0">{prefix}</span>
          <span>{name}</span>
        </>
      )}
    </button>
  );
};

interface TrackCardProps {
  track: Track;
  removeFromPlaylistCallback?: () => Promise<void>;
  playTrack: () => void;
}

const TrackCard: React.FC<TrackCardProps> = ({
  track,
  removeFromPlaylistCallback,
  playTrack,
}) => {
  const { user } = useAuth();
  const [showDropdown, setShowDropdown] = useState<boolean>(false);
  const [rightOffset, setRightOffset] = useState<number>(0);
  const { playlists, addTrackToPlaylist, createNewPlaylist } = usePlaylists();
  const [isCreatingPlaylist, setIsCreatingPlaylist] = useState<boolean>(false);
  const [isBusy, setIsBusy] = useState<boolean>(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [showEdit, setShowEdit] = useState(false);
  const [showDelete, setShowDelete] = useState(false);
  const refreshTrackLists = useRefreshTrackLists();

  const isReady = track.status === "READY";
  const isOwner = user?.userId === track.owner.userId;

  const addTo = async (playlistId: number) => {
    setIsBusy(true);
    setFeedback(null);
    try {
      await addTrackToPlaylist(playlistId, track.trackId);
      setShowDropdown(false);
    } catch (error) {
      setFeedback(messageFor(error, "Could not add the track."));
    } finally {
      setIsBusy(false);
    }
  };

  const createNewPlaylistEvent = async (formData: FormData): Promise<void> => {
    const title = String(formData.get("title") ?? "").trim();
    if (!title) return;

    setIsBusy(true);
    setFeedback(null);
    try {
      await createNewPlaylist(title);
      setIsCreatingPlaylist(false);
    } catch (error) {
      setFeedback(messageFor(error, "Could not create the playlist."));
    } finally {
      setIsBusy(false);
    }
  };

  return (
    <div className="hover:bg-gray-100/5 group flex p-3.5 gap-6 rounded-lg">
      <div className="size-20 shrink-0 rounded-sm items-center justify-center flex overflow-hidden">
        <img src={resolveAudioUrl(track.artworkUrl)} alt="" />
      </div>
      <div className="min-w-0">
        <h3 className="font-bold text-xl">
          <button
            type="button"
            onClick={playTrack}
            disabled={!isReady}
            className="text-left cursor-pointer hover:underline disabled:cursor-not-allowed disabled:opacity-60 focus-visible:outline-2 focus-visible:outline-accent rounded-sm"
          >
            <span className="sr-only">Play </span>
            {track.title}
          </button>
        </h3>
        <p>
          <UserRedirectLink user={track.owner} />
          {track.featuredArtists.length > 0 && (
            <span className="opacity-60"> feat. </span>
          )}
          {track.featuredArtists.map((artist, idx) => (
            <Fragment key={artist.userId}>
              {idx !== 0 && ", "}
              <UserRedirectLink user={artist} />
            </Fragment>
          ))}
        </p>
        <p className="opacity-60">
          {new Date(track.createdAt).getFullYear()}
          {track.status === "DRAFT" && " · Waiting for the file"}
          {track.status === "ENCODING" && " · Processing"}
        </p>
        {isOwner && (
          <div className="flex gap-4 text-sm mt-1">
            <button
              type="button"
              onClick={() => setShowEdit(true)}
              aria-label={`Edit ${track.title}`}
              className="underline underline-offset-4 opacity-70 hover:opacity-100 cursor-pointer focus-visible:outline-2 focus-visible:outline-accent rounded-sm"
            >
              Edit
            </button>
            <button
              type="button"
              onClick={() => setShowDelete(true)}
              aria-label={`Delete ${track.title}`}
              className="underline underline-offset-4 text-red-400 opacity-80 hover:opacity-100 cursor-pointer focus-visible:outline-2 focus-visible:outline-accent rounded-sm"
            >
              Delete
            </button>
          </div>
        )}
        {track.status === "FAILED" && (
          <p className="text-red-400 text-sm">
            Processing failed
            {track.failureReason ? `: ${track.failureReason}` : "."}
          </p>
        )}
      </div>
      <div className="h-full flex self-center ml-auto relative">
        {isReady && (
          <AddToPlaylistButton
            setRightOffset={setRightOffset}
            expanded={showDropdown}
            onClick={() => setShowDropdown((prev) => !prev)}
          />
        )}
        {removeFromPlaylistCallback ? (
          <button
            type="button"
            aria-label={`Remove ${track.title} from this playlist`}
            onClick={() => removeFromPlaylistCallback()}
            className="rounded-full size-8 opacity-0 pointer-coarse:opacity-60 group-hover:opacity-40 focus-visible:opacity-100 cursor-pointer duration-200 hover:opacity-80 hover:bg-gray-200/10 text-xl font-bold focus-visible:outline-2 focus-visible:outline-accent"
          >
            <span aria-hidden="true">-</span>
          </button>
        ) : undefined}
      </div>
      {showEdit && (
        <TrackEditDialog track={track} onClose={() => setShowEdit(false)} />
      )}
      {showDelete && (
        <ConfirmDialog
          title="Delete track"
          message={`Delete "${track.title}"? It is removed from every playlist and its audio and artwork are deleted. This cannot be undone.`}
          confirmLabel="Delete"
          onConfirm={async () => {
            await deleteTrack(track.trackId);
            await refreshTrackLists();
          }}
          onClose={() => setShowDelete(false)}
        />
      )}
      {showDropdown && (
        <DropdownMenu
          className="max-w-60 mt-14 w-full flex flex-col items-center p-4 text-white/80"
          style={{ right: rightOffset }}
          showDropdown={showDropdown}
          closeDropdown={() => setShowDropdown(false)}
        >
          {!user ? (
            <p>
              <Link to="/login" className="underline">
                Log in
              </Link>{" "}
              to add tracks to playlists.
            </p>
          ) : (
            <>
              <p className="opacity-60">Add to playlist</p>
              <div className="flex duration-200 w-full">
                {!isCreatingPlaylist ? (
                  <PlaylistOption
                    onClick={() => setIsCreatingPlaylist(true)}
                    name="New Playlist"
                    prefix="+"
                  />
                ) : (
                  <form
                    action={createNewPlaylistEvent}
                    className="flex items-center gap-1"
                  >
                    <Input
                      name="title"
                      placeholder="Title"
                      aria-label="New playlist title"
                      maxLength={255}
                      required
                    />
                    <button
                      disabled={isBusy}
                      aria-label="Create playlist"
                      className="hover:bg-white/20 rounded-sm cursor-pointer"
                    >
                      <img
                        src={tickSvg}
                        alt=""
                        className="invert size-10 outline-0 border-white"
                      />
                    </button>
                  </form>
                )}
              </div>
              <hr className="w-full opacity-30" />
              <div className="flex flex-col w-full">
                {playlists.length === 0 && <p>No playlists</p>}
                {playlists.map((playlist) => (
                  <PlaylistOption
                    key={playlist.playlistId}
                    onClick={() => void addTo(playlist.playlistId)}
                    name={playlist.title}
                    disabled={isBusy}
                  />
                ))}
              </div>
              {feedback && (
                <p role="alert" className="text-red-400 text-sm mt-2">
                  {feedback}
                </p>
              )}
            </>
          )}
        </DropdownMenu>
      )}
    </div>
  );
};

export default TrackCard;
