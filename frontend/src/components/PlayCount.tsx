import useTrackStats from "@/hooks/useTrackStats";

const compact = new Intl.NumberFormat(undefined, { notation: "compact" });

const PlayCount: React.FC<{ trackId: number }> = ({ trackId }) => {
  const { data } = useTrackStats(trackId);
  if (!data || data.playCount === 0) return null;
  return (
    <span className="hidden whitespace-nowrap text-sm text-fg-muted sm:inline">
      {compact.format(data.playCount)} {data.playCount === 1 ? "play" : "plays"}
    </span>
  );
};

export default PlayCount;
