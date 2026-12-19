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
      className="group flex w-36 shrink-0 flex-col items-center gap-3 rounded-card p-3 transition-colors hover:bg-raised sm:w-40"
    >
      <Avatar
        user={user}
        size="medium"
        withHover={false}
        className="size-24 transition-transform duration-200 group-hover:scale-[1.03] sm:size-28"
      />
      <span className="line-clamp-2 text-center font-semibold leading-snug">
        {user.displayName}
      </span>
    </Link>
  );
};

export default ArtistCard;
