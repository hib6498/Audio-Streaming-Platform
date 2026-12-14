import { Link } from "react-router-dom";
import type { Playlist } from "@/api/types";
import { resolveAudioUrl } from "@/api/urls";

interface AlbumCardProps {
  playlist: Playlist;
}

const AlbumCard: React.FC<AlbumCardProps> = ({ playlist }) => {
  return (
    <Link
      to={`/playlist/${playlist.playlistId}`}
      className="flex flex-col items-center w-44 shrink-0 gap-2 p-2 rounded-sm box-content hover:bg-gray-100/5 focus-visible:outline-2 focus-visible:outline-accent"
    >
      <div className="size-40 border border-white/40 rounded-sm items-center justify-center flex overflow-hidden">
        <img src={resolveAudioUrl(playlist.artworkUrl)} alt="" />
      </div>
      <span className="line-clamp-2 leading-snug text-center">
        {playlist.title}
      </span>
    </Link>
  );
};

export default AlbumCard;
