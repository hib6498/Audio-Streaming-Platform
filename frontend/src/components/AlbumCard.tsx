import { Link } from "react-router-dom";
import type { Playlist } from "@/api/types";
import { resolveAudioUrl } from "@/api/urls";
import Cover from "./Cover";

interface AlbumCardProps {
  playlist: Playlist;
}

const AlbumCard: React.FC<AlbumCardProps> = ({ playlist }) => {
  return (
    <Link
      to={`/playlist/${playlist.playlistId}`}
      className="group flex w-40 shrink-0 flex-col gap-3 rounded-card p-2 transition-colors hover:bg-raised sm:w-44"
    >
      <Cover
        src={resolveAudioUrl(playlist.artworkUrl)}
        className="shadow-lg shadow-black/30 transition-transform duration-200 group-hover:-translate-y-0.5"
      />
      <span className="min-w-0">
        <span className="line-clamp-2 font-semibold leading-snug">
          {playlist.title}
        </span>
        <span className="mt-0.5 block truncate text-sm text-fg-muted">
          by {playlist.owner.displayName}
        </span>
      </span>
    </Link>
  );
};

export default AlbumCard;
