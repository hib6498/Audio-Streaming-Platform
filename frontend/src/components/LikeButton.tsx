import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import { cn } from "@sglara/cn";
import type { TrackStats } from "@/api/types";
import { ENGAGEMENT_BASE_URL } from "@/api/urls";
import useAuth from "@/hooks/useAuth";
import { getTrackStats, setTrackLiked } from "@/services/engagementService";
import Icon from "./Icon";

interface LikeButtonProps {
  trackId: number;
  title: string;
}

/** Renders nothing until the counts arrive, so a service outage only hides likes. */
const LikeButton: React.FC<LikeButtonProps> = ({ trackId, title }) => {
  const { user, isReady } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const key = ["track-stats", user?.userId ?? null, trackId];

  const { data: stats } = useQuery({
    queryKey: key,
    queryFn: () => getTrackStats(trackId),
    enabled: isReady && ENGAGEMENT_BASE_URL !== "",
    staleTime: 30_000,
    retry: false,
  });

  const toggle = useMutation({
    mutationFn: (liked: boolean) => setTrackLiked(trackId, liked),
    onMutate: async (liked) => {
      await queryClient.cancelQueries({ queryKey: key });
      const before = queryClient.getQueryData<TrackStats>(key);
      if (before) {
        queryClient.setQueryData<TrackStats>(key, {
          ...before,
          liked,
          likeCount: Math.max(0, before.likeCount + (liked ? 1 : -1)),
        });
      }
      return { before };
    },
    onError: (_error, _liked, context) => {
      queryClient.setQueryData(key, context?.before);
    },
    onSettled: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: key }),
        queryClient.invalidateQueries({ queryKey: ["liked-tracks"] }),
      ]),
  });

  if (!stats) return null;

  return (
    <button
      type="button"
      onClick={() => (user ? toggle.mutate(!stats.liked) : navigate("/login"))}
      disabled={toggle.isPending}
      aria-pressed={stats.liked}
      aria-label={`Like ${title}`}
      className={cn(
        "flex h-10 min-w-10 items-center justify-center gap-1 rounded-full px-2 text-sm transition-colors hover:bg-hover",
        stats.liked ? "text-accent" : "text-fg-muted hover:text-fg",
      )}
    >
      <Icon name="heart" className={cn("size-4.5", stats.liked && "fill-current")} />
      {stats.likeCount > 0 && <span aria-hidden="true">{stats.likeCount}</span>}
    </button>
  );
};

export default LikeButton;
