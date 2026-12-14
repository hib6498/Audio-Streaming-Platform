import { Link } from "react-router-dom";
import type { UserRef } from "@/api/types";
import Avatar from "./Avatar";

interface ArtistCardProps {
  user: UserRef;
}

const ArtistCard: React.FC<ArtistCardProps> = ({ user }) => {
  return (
    <Link
      to={`/user/${user.userId}`}
      className="flex flex-col items-center w-44 shrink-0 gap-2 rounded-md focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent"
    >
      <Avatar user={user} size="large" />
      <span className="line-clamp-2 font-semibold hover:opacity-80 leading-snug text-center">
        {user.displayName}
      </span>
    </Link>
  );
};

export default ArtistCard;
