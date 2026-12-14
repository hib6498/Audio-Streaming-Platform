import { useCallback, useMemo } from "react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import PlaylistContext from "./PlaylistContext";
import {
  addToPlaylist,
  createPlaylist,
  getAllPlaylistsForUser,
  removeTrackFromPlaylist,
} from "@/services/playlistService";
import useAuth from "@/hooks/useAuth";

const PlaylistContextProvider: React.FC<{ children: React.ReactNode }> = ({
  children,
}) => {
  const { user } = useAuth();
  const queryClient = useQueryClient();
  const userId = user?.userId;

  const { data } = useQuery({
    queryKey: ["my-playlists", userId],
    queryFn: () => getAllPlaylistsForUser(userId as number),
    enabled: userId !== undefined,
  });
  const playlists = useMemo(() => (userId === undefined ? [] : (data ?? [])), [userId, data]);

  const createNewPlaylist = useCallback(
    async (title: string): Promise<void> => {
      await createPlaylist(title);
      await queryClient.invalidateQueries({ queryKey: ["my-playlists"] });
      await queryClient.invalidateQueries({ queryKey: ["playlists-of-user"] });
    },
    [queryClient],
  );

  const addTrackToPlaylist = useCallback(
    async (playlistId: number, trackId: number): Promise<void> => {
      await addToPlaylist(playlistId, trackId);
      await queryClient.invalidateQueries({
        queryKey: ["playlist-tracks", playlistId],
      });
    },
    [queryClient],
  );

  const removeFromPlaylist = useCallback(
    async (playlistId: number, trackId: number): Promise<void> => {
      await removeTrackFromPlaylist(playlistId, trackId);
      await queryClient.invalidateQueries({
        queryKey: ["playlist-tracks", playlistId],
      });
    },
    [queryClient],
  );

  return (
    <PlaylistContext.Provider
      value={{ playlists, createNewPlaylist, addTrackToPlaylist, removeFromPlaylist }}
    >
      {children}
    </PlaylistContext.Provider>
  );
};

export default PlaylistContextProvider;
