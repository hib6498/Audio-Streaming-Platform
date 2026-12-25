import { useQuery, type QueryKey } from "@tanstack/react-query";
import useDebouncedValue from "./useDebouncedValue";

const DEBOUNCE_MS = 250;

/**
 * Searches once typing pauses. Results are only ever those of the text now in the
 * box: while it differs from the text that was searched, nothing is returned, so
 * an old match cannot be picked. A request nobody waits for any more is aborted.
 */
const useDebouncedSearch = <T>(
  queryKey: QueryKey,
  query: string,
  searchable: boolean,
  search: (query: string, signal: AbortSignal) => Promise<T>,
) => {
  const debounced = useDebouncedValue(query, DEBOUNCE_MS);
  const settled = query === debounced;

  const result = useQuery({
    queryKey: [...queryKey, debounced],
    queryFn: ({ signal }) => search(debounced, signal),
    enabled: searchable && settled,
    staleTime: 30_000,
    retry: false,
  });

  const current = searchable && settled;
  return {
    data: current ? result.data : undefined,
    error: current ? result.error : null,
  };
};

export default useDebouncedSearch;
