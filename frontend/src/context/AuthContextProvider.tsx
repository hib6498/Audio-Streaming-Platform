import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useNavigate } from "react-router-dom";
import type { CurrentUser } from "@/api/types";
import { bustCache } from "@/api/urls";
import {
  clearAccessToken,
  getAccessToken,
  onSessionLost,
  refreshAccessToken,
  setAccessToken,
} from "@/api/session";
import { getCurrentUser, logoutUser } from "@/services/authService";
import AuthContext from "./AuthContext";

const CACHE_KEY = "cache-user";

const readCachedUser = (): CurrentUser | null => {
  try {
    const raw = localStorage.getItem(CACHE_KEY);
    return raw ? (JSON.parse(raw) as CurrentUser) : null;
  } catch {
    return null;
  }
};

const writeCachedUser = (user: CurrentUser | null): void => {
  try {
    if (user) localStorage.setItem(CACHE_KEY, JSON.stringify(user));
    else localStorage.removeItem(CACHE_KEY);
  } catch {
    // Storage can be blocked; the cache is only a convenience.
  }
};

const AuthContextProvider: React.FC<{ children: ReactNode }> = ({
  children,
}) => {
  // The cached user only avoids a flash of "Log in" while the session is checked.
  const [user, setUserState] = useState<CurrentUser | null>(readCachedUser);
  const [isReady, setIsReady] = useState(false);
  const navigate = useNavigate();

  const userRef = useRef(user);
  const readyRef = useRef(false);

  useEffect(() => {
    userRef.current = user;
  }, [user]);

  const setUser = useCallback((next: CurrentUser | null) => {
    setUserState(next);
    writeCachedUser(next);
  }, []);

  const endSession = useCallback(() => {
    clearAccessToken();
    setUser(null);
  }, [setUser]);

  const login = useCallback(
    async (token: string, navigateTo: string | null): Promise<void> => {
      setAccessToken(token);
      try {
        setUser(await getCurrentUser());
      } catch (error) {
        clearAccessToken();
        throw error;
      }
      if (navigateTo) navigate(navigateTo);
    },
    [navigate, setUser],
  );

  const logout = useCallback(() => {
    void logoutUser();
    endSession();
    navigate("/login");
  }, [endSession, navigate]);

  const avatarUpdated = useCallback(() => {
    const current = userRef.current;
    if (current) setUser({ ...current, avatarUrl: bustCache(current.avatarUrl) });
  }, [setUser]);

  // The refresh failed during a request: the session is gone.
  useEffect(() => {
    onSessionLost(() => {
      const wasLoggedIn = userRef.current !== null;
      endSession();
      if (wasLoggedIn && readyRef.current) navigate("/login");
    });
    return () => onSessionLost(null);
  }, [endSession, navigate]);

  // First load: validate the stored session against the server.
  useEffect(() => {
    let cancelled = false;

    const init = async () => {
      try {
        if (!getAccessToken()) {
          // No token. Only a returning user (cached profile) can have a refresh
          // cookie, so anonymous visitors make no pointless refresh call.
          if (!userRef.current) return;
          await refreshAccessToken();
        }
        const me = await getCurrentUser();
        if (!cancelled) setUser(me);
      } catch {
        if (!cancelled) endSession();
      } finally {
        if (!cancelled) {
          readyRef.current = true;
          setIsReady(true);
        }
      }
    };

    void init();
    return () => {
      cancelled = true;
    };
  }, [endSession, setUser]);

  return (
    <AuthContext.Provider
      value={{ user, isReady, setUser, login, logout, avatarUpdated }}
    >
      {children}
    </AuthContext.Provider>
  );
};

export default AuthContextProvider;
