import type { Playlist } from "@/api/types";

interface PlaylistContextType {
  /** Every playlist of the logged-in user, newest first. Empty when logged out. */
  playlists: Playlist[];
  createNewPlaylist: (title: string) => Promise<void>;
  addTrackToPlaylist: (playlistId: number, trackId: number) => Promise<void>;
  removeFromPlaylist: (playlistId: number, trackId: number) => Promise<void>;
}

export type { PlaylistContextType };
