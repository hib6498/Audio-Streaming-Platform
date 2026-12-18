import { useInfiniteQuery, type QueryKey } from "@tanstack/react-query";
import type { Page } from "@/api/types";

/**
 * Loads a contract page envelope one page at a time and exposes the flattened
 * `items`. Call `fetchNextPage` from a "Load more" button.
 */
const usePagedQuery = <T>(
  queryKey: QueryKey,
  fetchPage: (page: number) => Promise<Page<T>>,
  enabled = true,
) => {
  const query = useInfiniteQuery({
    queryKey,
    queryFn: ({ pageParam }) => fetchPage(pageParam),
    initialPageParam: 0,
    getNextPageParam: (last) =>
      last.page + 1 < last.totalPages ? last.page + 1 : undefined,
    enabled,
  });

  const items = query.data?.pages.flatMap((p) => p.items ?? []) ?? [];
  return { ...query, items };
};

export default usePagedQuery;
