import { QueryClient } from "@tanstack/react-query";

export const createQueryClient = () => {
  // going back to a page should not download it all again; changes made here invalidate their queries
  const client = new QueryClient({ defaultOptions: { queries: { staleTime: 30_000 } } });
  // listening adds to the history without invalidating anything
  client.setQueryDefaults(["recently-played"], { staleTime: 0 });
  return client;
};
