import { useCallback } from "react";
import { useQueryClient } from "@tanstack/react-query";

/** After a track is edited or deleted, every list that may show it is reloaded. */
const useRefreshTrackLists = () => {
  const queryClient = useQueryClient();
  return useCallback(
    () =>
      Promise.all(
        ["tracks", "my-tracks", "tracks-for-user", "playlist-tracks", "upload-track"].map(
          (key) => queryClient.invalidateQueries({ queryKey: [key] }),
        ),
      ),
    [queryClient],
  );
};

export default useRefreshTrackLists;
