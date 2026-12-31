import type { CurrentUser, TokenResponse } from "@/api/types";

interface AuthContextType {
  user: CurrentUser | null;
  /** `false` until the first session check (cached login, silent refresh) has finished. */
  isReady: boolean;
  setUser: (user: CurrentUser | null) => void;
  login: (session: TokenResponse, navigateTo: string | null) => Promise<void>;
  logout: () => void;
  /** Call after a new avatar was saved so every <Avatar> shows it. */
  avatarUpdated: () => void;
}

export type { AuthContextType };
