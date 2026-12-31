import { authApi } from "@/api/client";
import { withRefreshLock } from "@/api/session";
import type {
  CurrentUser,
  RegisterResponse,
  TokenResponse,
} from "@/api/types";
import type { LoginInfo, RegisterInfo } from "@/types/authDTO.types";

const registerUser = async (info: RegisterInfo): Promise<RegisterResponse> => {
  const { data } = await authApi.post<RegisterResponse>(
    "/auth/register",
    info,
  );
  return data;
};

const loginUser = async (info: LoginInfo): Promise<TokenResponse> => {
  const { data } = await authApi.post<TokenResponse>("/auth/login", info);
  return data;
};

/** Revokes the refresh cookie. Logging out must never fail, so errors are swallowed. */
const logoutUser = async (): Promise<void> => {
  try {
    // waits for a running refresh, so that the newest cookie is the one revoked
    await withRefreshLock(() => authApi.post("/auth/logout"));
  } catch {
    // The local session is cleared either way.
  }
};

const getCurrentUser = async (): Promise<CurrentUser> => {
  const { data } = await authApi.get<CurrentUser>("/users/me");
  return data;
};

export { registerUser, loginUser, logoutUser, getCurrentUser };
