import MyTracksPage from "@/components/MyTracksPage";
import { getRecentlyPlayedIds } from "@/services/engagementService";

const RecentlyPlayed: React.FC = () => (
  <MyTracksPage
    title="Recently played"
    queryKey="recently-played"
    fetchIds={getRecentlyPlayedIds}
    loginPrompt="Log in to see what you played"
    errorTitle="Could not load your history"
    emptyTitle="Nothing played yet"
    emptyText="Tracks you listen to will be listed here."
  />
);

export default RecentlyPlayed;
