import MyTracksPage from "@/components/MyTracksPage";
import { getLikedTrackIds } from "@/services/engagementService";

const LikedSongs: React.FC = () => (
  <MyTracksPage
    title="Liked songs"
    queryKey="liked-tracks"
    fetchIds={getLikedTrackIds}
    loginPrompt="Log in to see your liked songs"
    errorTitle="Could not load your liked songs"
    emptyTitle="No liked songs yet"
    emptyText="Tracks you like will be listed here."
  />
);

export default LikedSongs;
