import { useQuery } from "@tanstack/react-query";
import { searchUsers } from "@/services/searchService";
import useDebouncedValue from "./useDebouncedValue";

const DEBOUNCE_MS = 250;
// The server's limits, checked here so that no request is sent only to be refused.
const MIN_LENGTH = 2;
export const MAX_QUERY_LENGTH = 50;

const isSearchable = (query: string): boolean => {
  const length = [...query.replace(/^@/, "").trim()].length;
  return length >= MIN_LENGTH && length <= MAX_QUERY_LENGTH;
};

/**
 * Results are only ever those of the text now in the box: while it differs from
 * the text that was searched, nothing is returned, so an old match cannot be picked.
 */
const useUserSearch = (text: string) => {
  const query = text.trim();
  const debounced = useDebouncedValue(query, DEBOUNCE_MS);
  const searchable = isSearchable(query);
  const settled = query === debounced;

  const result = useQuery({
    queryKey: ["user-search", debounced],
    queryFn: ({ signal }) => searchUsers(debounced, signal),
    enabled: searchable && settled,
    staleTime: 30_000,
    retry: false,
  });

  const current = searchable && settled;
  return {
    searchable,
    users: current ? result.data : undefined,
    error: current ? result.error : null,
  };
};

export default useUserSearch;
