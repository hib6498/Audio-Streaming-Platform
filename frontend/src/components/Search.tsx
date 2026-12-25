import { useEffect, useId, useRef, useState, type KeyboardEvent } from "react";
import { useLocation, useNavigate, useSearchParams } from "react-router-dom";
import { cn } from "@sglara/cn";
import type { Track, UserRef } from "@/api/types";
import { resolveAudioUrl } from "@/api/urls";
import useDebouncedSearch from "@/hooks/useDebouncedSearch";
import useMusicPlayer from "@/hooks/useMusicPlayer";
import { getSuggestions } from "@/services/searchService";
import {
  isSearchable,
  MAX_QUERY_LENGTH,
  searchErrorMessage,
} from "@/utils/searchRules";
import Avatar from "./Avatar";
import CloseButton from "./CloseButton";
import Cover from "./Cover";
import Icon from "./Icon";

type Option =
  | { kind: "track"; track: Track }
  | { kind: "artist"; artist: UserRef }
  | { kind: "all" };

const Search: React.FC = () => {
  const id = useId();
  const listId = `${id}-list`;
  const navigate = useNavigate();
  const { pathname } = useLocation();
  const [params] = useSearchParams();
  const { play } = useMusicPlayer();
  const inputRef = useRef<HTMLInputElement>(null);

  const urlQuery = pathname === "/search" ? (params.get("q") ?? "") : "";
  const [text, setText] = useState(urlQuery);
  const [shownUrlQuery, setShownUrlQuery] = useState(urlQuery);
  const [open, setOpen] = useState(false);
  // -1: nothing is highlighted, so Enter goes to the full results.
  const [active, setActive] = useState(-1);
  const [expandedOnMobile, setExpandedOnMobile] = useState(false);

  // Back and forward change the address under the box; the box follows.
  if (urlQuery !== shownUrlQuery) {
    setShownUrlQuery(urlQuery);
    setText(urlQuery);
    setOpen(false);
  }

  useEffect(() => {
    if (expandedOnMobile) inputRef.current?.focus();
  }, [expandedOnMobile]);

  const query = text.trim();
  const searchable = isSearchable(query);
  const { data, error } = useDebouncedSearch(
    ["tracks", "search-suggest"],
    query,
    searchable,
    getSuggestions,
  );

  const tracks = data?.tracks ?? [];
  const artists = data?.artists ?? [];
  const options: Option[] = searchable
    ? [
        ...tracks.map((track): Option => ({ kind: "track", track })),
        ...artists.map((artist): Option => ({ kind: "artist", artist })),
        { kind: "all" },
      ]
    : [];
  const expanded = open && searchable;
  const activeIndex = Math.min(active, options.length - 1);
  const optionId = (index: number) => `${id}-option-${index}`;

  const close = () => {
    setOpen(false);
    setActive(-1);
    setExpandedOnMobile(false);
    inputRef.current?.blur();
  };

  const showAll = () => {
    if (!searchable) return;
    close();
    navigate(`/search?q=${encodeURIComponent(query)}`);
  };

  const choose = (option: Option) => {
    if (option.kind === "all") return showAll();
    close();
    if (option.kind === "track") {
      void play(option.track);
      return;
    }
    setText("");
    navigate(`/user/${option.artist.userId}`);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.nativeEvent.isComposing) return;

    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      setOpen(true);
      if (options.length === 0) return;
      // The cycle includes "nothing highlighted", one step before the first.
      const size = options.length + 1;
      const step = event.key === "ArrowDown" ? 1 : -1;
      setActive(((activeIndex + 1 + step + size) % size) - 1);
    } else if (event.key === "Enter") {
      event.preventDefault();
      if (expanded && activeIndex >= 0) choose(options[activeIndex]);
      else showAll();
    } else if (event.key === "Escape") {
      // A search input would otherwise also clear itself.
      event.preventDefault();
      if (expanded) {
        setOpen(false);
        setActive(-1);
      } else close();
    }
  };

  const status = !expanded
    ? ""
    : error
      ? searchErrorMessage(error)
      : !data
        ? "Searching..."
        : tracks.length + artists.length === 0
          ? "No matches."
          : "";

  const optionProps = (index: number) => ({
    id: optionId(index),
    role: "option",
    "aria-selected": index === activeIndex,
    onMouseEnter: () => setActive(index),
    onClick: () => choose(options[index]),
    className: cn(
      "flex cursor-pointer items-center gap-3 px-3 py-2",
      index === activeIndex && "bg-hover",
    ),
  });

  const heading = "px-3 pb-1 pt-2 text-xs font-bold uppercase text-fg-subtle";

  return (
    <>
      <button
        type="button"
        aria-label="Open search"
        onClick={() => setExpandedOnMobile(true)}
        className="ml-auto inline-flex size-10 shrink-0 items-center justify-center rounded-full text-fg-muted hover:bg-hover hover:text-fg sm:hidden"
      >
        <Icon name="search" />
      </button>

      <div
        className={cn(
          "min-w-0 items-center gap-2 sm:relative sm:flex sm:max-w-sm sm:grow",
          // On a small screen the box takes over the whole header while in use.
          expandedOnMobile
            ? "max-sm:absolute max-sm:inset-x-0 max-sm:top-0 max-sm:z-40 max-sm:flex max-sm:h-16 max-sm:bg-canvas max-sm:px-4"
            : "max-sm:hidden",
        )}
      >
        <div className="relative min-w-0 grow">
          <Icon
            name="search"
            className="pointer-events-none absolute left-3.5 top-1/2 size-4.5 -translate-y-1/2 text-fg-subtle"
          />
          <input
            ref={inputRef}
            type="search"
            role="combobox"
            aria-label="Search songs and artists"
            aria-autocomplete="list"
            aria-expanded={expanded}
            aria-controls={listId}
            aria-activedescendant={
              expanded && activeIndex >= 0 ? optionId(activeIndex) : undefined
            }
            autoComplete="off"
            enterKeyHint="search"
            maxLength={MAX_QUERY_LENGTH}
            placeholder="Search songs and artists"
            value={text}
            onChange={(e) => {
              setText(e.target.value);
              setActive(-1);
              setOpen(true);
            }}
            onFocus={() => setOpen(true)}
            onBlur={() => setOpen(false)}
            onKeyDown={onKeyDown}
            className="w-full min-w-0 rounded-full border border-line bg-panel py-2 pl-10 pr-4 text-sm text-fg placeholder:text-fg-subtle"
          />
        </div>
        <CloseButton
          aria-label="Close search"
          onClick={close}
          className="shrink-0 sm:hidden"
        />

        <div
          hidden={!expanded}
          // Keeps focus in the input, so the list is still there for the click.
          onMouseDown={(e) => e.preventDefault()}
          className="absolute inset-x-0 top-full z-40 mt-2 max-h-[70vh] overflow-y-auto rounded-xl border border-line bg-raised py-1 shadow-pop max-sm:mx-2 max-sm:mt-0"
        >
          <p role="status" className={cn("px-3 py-2 text-sm text-fg-muted", !status && "sr-only")}>
            {status}
          </p>
          <div id={listId} role="listbox" aria-label="Search suggestions">
            {tracks.length > 0 && (
              <div role="group" aria-label="Songs">
                <p aria-hidden="true" className={heading}>Songs</p>
                {tracks.map((track, i) => (
                  <div key={track.trackId} {...optionProps(i)}>
                    <Cover src={resolveAudioUrl(track.artworkUrl)} className="size-10 shrink-0 rounded-md" />
                    <span className="min-w-0">
                      <span className="block truncate font-semibold">{track.title}</span>
                      <span className="block truncate text-xs text-fg-muted">
                        {[track.owner, ...track.featuredArtists]
                          .map((a) => a.displayName)
                          .join(", ")}
                      </span>
                    </span>
                  </div>
                ))}
              </div>
            )}
            {artists.length > 0 && (
              <div role="group" aria-label="Artists">
                <p aria-hidden="true" className={heading}>Artists</p>
                {artists.map((artist, i) => (
                  <div key={artist.userId} {...optionProps(tracks.length + i)}>
                    <Avatar user={artist} withHover={false} className="size-10 text-sm" />
                    <span className="truncate font-semibold">{artist.displayName}</span>
                  </div>
                ))}
              </div>
            )}
            {searchable && (
              <div {...optionProps(options.length - 1)}>
                <Icon name="search" className="size-4.5 text-fg-subtle" />
                <span className="truncate text-sm">See all results for “{query}”</span>
              </div>
            )}
          </div>
        </div>
      </div>
    </>
  );
};

export default Search;
