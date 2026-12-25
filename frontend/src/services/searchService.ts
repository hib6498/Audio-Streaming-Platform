import { audioApi } from "@/api/client";
import { ensurePage, UnexpectedResponseError } from "@/api/page";
import type {
  Page,
  SearchSuggestions,
  Track,
  UserRef,
  UserSearchResult,
} from "@/api/types";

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

const getSuggestions = async (
  q: string,
  signal?: AbortSignal,
): Promise<SearchSuggestions> => {
  const { data } = await audioApi.get<unknown>("/search/suggest", {
    params: { q },
    signal,
  });
  const found = data as Partial<SearchSuggestions> | null;
  if (!Array.isArray(found?.tracks) || !Array.isArray(found.artists)) {
    throw new UnexpectedResponseError("expected tracks and artists");
  }
  return found as SearchSuggestions;
};

const searchTracks = async (q: string, page = 0): Promise<Page<Track>> => {
  const { data } = await audioApi.get<unknown>("/search/tracks", {
    params: { q, page },
  });
  return ensurePage<Track>(data);
};

const searchArtists = async (q: string, page = 0): Promise<Page<UserRef>> => {
  const { data } = await audioApi.get<unknown>("/search/artists", {
    params: { q, page },
  });
  return ensurePage<UserRef>(data);
};

export { searchUsers, getSuggestions, searchTracks, searchArtists };
