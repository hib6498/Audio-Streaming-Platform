import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { useNavigate } from "react-router-dom";
import type { CurrentUser, TokenResponse } from "@/api/types";
import { bustCache } from "@/api/urls";
import {
  clearAccessToken,
  isSessionRejected,
  onSessionLost,
  setSession,
  USER_CACHE_KEY,
} from "@/api/session";
import { getCurrentUser, logoutUser } from "@/services/authService";
import AuthContext from "./AuthContext";

const readCachedUser = (): CurrentUser | null => {
  try {
    const raw = localStorage.getItem(USER_CACHE_KEY);
    return raw ? (JSON.parse(raw) as CurrentUser) : null;
  } catch {
    return null;
  }
};

const writeCachedUser = (user: CurrentUser | null): void => {
  try {
    if (user) localStorage.setItem(USER_CACHE_KEY, JSON.stringify(user));
    else localStorage.removeItem(USER_CACHE_KEY);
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
    async (session: TokenResponse, navigateTo: string | null): Promise<void> => {
      setSession(session);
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

  // Signing in or out in another tab applies here too.
  useEffect(() => {
    const onStorage = (event: StorageEvent) => {
      if (event.key !== USER_CACHE_KEY) return;
      const next = readCachedUser();
      // a token of the previous account must not be used for the next one
      if (next?.userId !== userRef.current?.userId) clearAccessToken();
      userRef.current = next;
      setUserState(next);
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, []);

  // First load: restore the session of a returning user.
  useEffect(() => {
    let cancelled = false;

    const init = async () => {
      try {
        // Only a returning user (cached profile) can have a refresh cookie, so
        // anonymous visitors make no pointless calls.
        if (!userRef.current) return;
        // the API client fetches an access token before sending this
        const me = await getCurrentUser();
        if (!cancelled) setUser(me);
      } catch (error) {
        if (!cancelled && isSessionRejected(error)) endSession();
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
