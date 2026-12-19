import Icon from "./Icon";

/**
 * API Contract v1 has no search endpoint, so the box is shown but disabled
 * instead of pretending to work. Wire it up when the endpoint exists.
 */
const Search: React.FC = () => {
  return (
    <div className="relative hidden min-w-0 max-w-sm grow sm:block">
      <Icon
        name="search"
        className="pointer-events-none absolute left-3.5 top-1/2 size-4.5 -translate-y-1/2 text-fg-subtle"
      />
      <input
        type="search"
        placeholder="Search is coming soon"
        title="Search (coming soon)"
        aria-label="Search (coming soon)"
        disabled
        className="w-full min-w-0 rounded-full border border-line bg-panel py-2 pl-10 pr-4 text-sm text-fg placeholder:text-fg-subtle disabled:cursor-not-allowed disabled:opacity-70"
      />
    </div>
  );
};

export default Search;
