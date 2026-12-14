import searchIcon from "@/assets/search-white.png";

/**
 * API Contract v1 has no search endpoint, so the box is shown but disabled
 * instead of pretending to work. Wire it up when the endpoint exists.
 */
const Search: React.FC = () => {
  return (
    <div className="relative grow min-w-0 max-w-84">
      <input
        type="search"
        placeholder="Search"
        title="Search (coming soon)"
        aria-label="Search (coming soon)"
        disabled
        className="border py-2 pl-4 pr-12 rounded-full w-full min-w-0 disabled:opacity-50 disabled:cursor-not-allowed"
      />
      <img
        src={searchIcon}
        className="size-7 absolute top-1.5 right-4 opacity-40 pointer-events-none"
        alt=""
        aria-hidden="true"
      />
    </div>
  );
};

export default Search;
