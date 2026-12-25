import { audioApi } from "@/api/client";
import { UnexpectedResponseError } from "@/api/page";
import type { UserSearchResult } from "@/api/types";

const searchUsers = async (
  q: string,
  signal?: AbortSignal,
): Promise<UserSearchResult[]> => {
  const { data } = await audioApi.get<unknown>("/search/users", {
    params: { q },
    signal,
  });
  if (!Array.isArray(data)) {
    throw new UnexpectedResponseError("expected a list of users");
  }
  return data as UserSearchResult[];
};

export { searchUsers };
