import { searchUsers } from "@/services/searchService";
import { isSearchable } from "@/utils/searchRules";
import useDebouncedSearch from "./useDebouncedSearch";

const useUserSearch = (text: string) => {
  const query = text.trim();
  // A leading "@" asks for a username and does not count towards the length.
  const searchable = isSearchable(query.replace(/^@/, ""));
  const { data, error } = useDebouncedSearch(
    ["user-search"],
    query,
    searchable,
    searchUsers,
  );
  return { searchable, users: data, error };
};

export default useUserSearch;
