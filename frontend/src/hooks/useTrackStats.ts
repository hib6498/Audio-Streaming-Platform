import { useQuery } from "@tanstack/react-query";
import { ENGAGEMENT_BASE_URL } from "@/api/urls";
import { getTrackStats } from "@/services/engagementService";
import useAuth from "./useAuth";

/** Counts for one track. `data` stays undefined while unavailable. */
const useTrackStats = (trackId: number) => {
  const { user, isReady } = useAuth();
  const queryKey = ["track-stats", user?.userId ?? null, trackId];
  const query = useQuery({
    queryKey,
    queryFn: () => getTrackStats(trackId),
    enabled: isReady && ENGAGEMENT_BASE_URL !== "",
    staleTime: 30_000,
    retry: false,
  });
  return { ...query, queryKey };
};

export default useTrackStats;
