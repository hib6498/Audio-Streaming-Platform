import { Fragment, useState } from "react";
import { Link } from "react-router-dom";
import type { Track, UserRef } from "@/api/types";
import { resolveAudioUrl } from "@/api/urls";
import { messageFor } from "@/api/errors";
import AddToPlaylistButton from "./AddToPlaylistButton";
import DropdownMenu from "./DropdownMenu";
import usePlaylists from "@/hooks/usePlaylists";
import useAuth from "@/hooks/useAuth";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import Input from "./Input";
import ConfirmDialog from "./ConfirmDialog";
import TrackEditDialog from "./TrackEditDialog";
import FieldError from "./FieldError";
import Cover from "./Cover";
import Icon from "./Icon";
import LikeButton from "./LikeButton";
import PlayCount from "./PlayCount";
import useRefreshTrackLists from "@/hooks/useRefreshTrackLists";
import { deleteTrack } from "@/services/trackService";
import { cn } from "@sglara/cn";

const UserRedirectLink: React.FC<{ user: UserRef }> = ({ user }) => (
  <Link
    to={`/user/${user.userId}`}
    className="rounded-sm text-fg-muted transition-colors hover:text-fg hover:underline"
  >
    {user.displayName}
  </Link>
);

const IconButton: React.FC<
  React.ButtonHTMLAttributes<HTMLButtonElement> & {
    icon: "edit" | "trash" | "minus";
    danger?: boolean;
  }
> = ({ icon, danger, className, ...props }) => (
  <button
    type="button"
    className={cn(
      "flex size-10 items-center justify-center rounded-full text-fg-muted transition-colors hover:bg-hover",
      danger ? "hover:text-danger" : "hover:text-fg",
      className,
    )}
    {...props}
  >
    <Icon name={icon} className="size-4.5" />
  </button>
);

const menuItem =
  "flex w-full items-center gap-2 rounded-lg px-2 py-2.5 text-left font-semibold transition-colors hover:bg-hover";

const STATUS_LABEL: Partial<Record<Track["status"], string>> = {
  DRAFT: "Waiting for the file",
  ENCODING: "Processing",
  FAILED: "Failed",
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
  const { track: current, playing, toggle, addToQueue, queueNext } = useMusicPlayer();
  const [showDropdown, setShowDropdown] = useState<boolean>(false);
  const { playlists, addTrackToPlaylist, createNewPlaylist } = usePlaylists();
  const [isCreatingPlaylist, setIsCreatingPlaylist] = useState<boolean>(false);
  const [isBusy, setIsBusy] = useState<boolean>(false);
  const [feedback, setFeedback] = useState<string | null>(null);
  const [showEdit, setShowEdit] = useState(false);
  const [showDelete, setShowDelete] = useState(false);
  const refreshTrackLists = useRefreshTrackLists();

  const isReady = track.status === "READY";
  const isOwner = user?.userId === track.owner.userId;
  const isCurrent = current?.trackId === track.trackId;
  const isPlayingNow = isCurrent && playing;
  const statusLabel = STATUS_LABEL[track.status];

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
    <div
      className={cn(
        "group relative flex items-center gap-3 rounded-card p-2.5 pr-2 transition-colors hover:bg-raised sm:gap-4 sm:p-3",
        isCurrent && "bg-accent-soft hover:bg-accent-soft",
      )}
    >
      <div className="relative size-14 shrink-0 sm:size-16">
        <Cover src={resolveAudioUrl(track.artworkUrl)} className="size-full rounded-lg" />
        <button
          type="button"
          onClick={isCurrent ? toggle : playTrack}
          disabled={!isReady}
          aria-label={
            isPlayingNow ? `Pause ${track.title}` : `Play ${track.title}`
          }
          className={cn(
            "absolute inset-0 flex items-center justify-center rounded-lg bg-canvas/60 text-white opacity-0 transition-opacity focus-visible:opacity-100 pointer-coarse:opacity-100 group-hover:opacity-100 disabled:cursor-not-allowed disabled:opacity-0 pointer-coarse:disabled:opacity-0",
            isPlayingNow && "opacity-100",
          )}
        >
          {isPlayingNow ? (
            <Icon name="pause" className="size-6" />
          ) : (
            <Icon name="play" className="size-6" />
          )}
        </button>
      </div>

      <div className="min-w-0 flex-1">
        <h3 className="flex items-center gap-2 font-display text-base font-bold sm:text-lg">
          <span
            className={cn("truncate", isCurrent && "text-accent-strong")}
          >
            {track.title}
          </span>
          {isCurrent && (
            <span
              className="eq shrink-0 text-accent"
              data-paused={!playing}
              aria-hidden="true"
            >
              <span />
              <span />
              <span />
            </span>
          )}
        </h3>
        <p className="truncate text-sm sm:text-base">
          <UserRedirectLink user={track.owner} />
          {track.featuredArtists.length > 0 && (
            <span className="text-fg-subtle"> feat. </span>
          )}
          {track.featuredArtists.map((artist, idx) => (
            <Fragment key={artist.userId}>
              {idx !== 0 && ", "}
              <UserRedirectLink user={artist} />
            </Fragment>
          ))}
        </p>
        <p className="flex flex-wrap items-center gap-x-2 text-xs text-fg-subtle">
          <span>{new Date(track.createdAt).getFullYear()}</span>
          {statusLabel && (
            <span
              className={cn(
                "inline-flex items-center gap-1 rounded-full px-2 py-0.5 font-semibold",
                track.status === "FAILED"
                  ? "bg-danger-soft text-danger"
                  : "bg-hover text-fg-muted",
              )}
            >
              {track.status === "FAILED" && (
                <Icon name="warning" className="size-3" />
              )}
              {statusLabel}
            </span>
          )}
        </p>
        {track.status === "FAILED" && track.failureReason && (
          <p className="mt-1 text-sm text-danger">{track.failureReason}</p>
        )}
      </div>

      <div className="flex shrink-0 items-center">
        {isOwner && (
          <>
            <IconButton
              icon="edit"
              onClick={() => setShowEdit(true)}
              aria-label={`Edit ${track.title}`}
            />
            <IconButton
              icon="trash"
              danger
              onClick={() => setShowDelete(true)}
              aria-label={`Delete ${track.title}`}
            />
          </>
        )}
        <PlayCount trackId={track.trackId} />
        {isReady && <LikeButton trackId={track.trackId} title={track.title} />}
        {isReady && (
          <AddToPlaylistButton
            expanded={showDropdown}
            onClick={() => setShowDropdown((prev) => !prev)}
          />
        )}
        {removeFromPlaylistCallback && (
          <IconButton
            icon="minus"
            aria-label={`Remove ${track.title} from this playlist`}
            onClick={() => void removeFromPlaylistCallback()}
          />
        )}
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
          className="right-2 top-full mt-1 flex w-[min(18rem,calc(100vw-2rem))] flex-col gap-2 p-3"
          showDropdown={showDropdown}
          closeDropdown={() => setShowDropdown(false)}
        >
          <button
            type="button"
            className={menuItem}
            onClick={() => {
              queueNext(track);
              setShowDropdown(false);
            }}
          >
            <Icon name="next" className="size-4.5" />
            Play next
          </button>
          <button
            type="button"
            className={menuItem}
            onClick={() => {
              addToQueue(track);
              setShowDropdown(false);
            }}
          >
            <Icon name="queue" className="size-4.5" />
            Add to queue
          </button>
          <hr className="border-line" />
          {!user ? (
            <p className="p-1 text-fg-muted">
              <Link to="/login" className="font-semibold text-accent underline underline-offset-4">
                Log in
              </Link>{" "}
              to add tracks to playlists.
            </p>
          ) : (
            <>
              <p className="px-1 text-xs font-bold uppercase tracking-[0.12em] text-fg-subtle">
                Add to playlist
              </p>
              {!isCreatingPlaylist ? (
                <button
                  type="button"
                  onClick={() => setIsCreatingPlaylist(true)}
                  className="flex w-full items-center gap-2 rounded-lg px-2 py-2.5 text-left font-semibold text-accent transition-colors hover:bg-hover"
                >
                  <Icon name="plus" className="size-4.5" />
                  New playlist
                </button>
              ) : (
                <form
                  action={createNewPlaylistEvent}
                  className="flex items-center gap-2"
                >
                  <Input
                    name="title"
                    placeholder="Playlist title"
                    aria-label="New playlist title"
                    maxLength={255}
                    required
                    className="min-w-0 py-2"
                  />
                  <button
                    type="submit"
                    disabled={isBusy}
                    aria-label="Create playlist"
                    className="flex size-10 shrink-0 items-center justify-center rounded-full bg-accent text-on-accent transition-colors hover:bg-accent-strong disabled:opacity-50"
                  >
                    <Icon name="check" />
                  </button>
                </form>
              )}
              <hr className="border-line" />
              <div className="flex max-h-56 flex-col overflow-y-auto">
                {playlists.length === 0 && (
                  <p className="px-2 py-2 text-fg-muted">No playlists yet.</p>
                )}
                {playlists.map((playlist) => (
                  <button
                    key={playlist.playlistId}
                    type="button"
                    onClick={() => void addTo(playlist.playlistId)}
                    disabled={isBusy}
                    className="truncate rounded-lg px-2 py-2.5 text-left transition-colors hover:bg-hover disabled:opacity-50"
                  >
                    {playlist.title}
                  </button>
                ))}
              </div>
              {feedback && <FieldError>{feedback}</FieldError>}
            </>
          )}
        </DropdownMenu>
      )}
    </div>
  );
};

export default TrackCard;
