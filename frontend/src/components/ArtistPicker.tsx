import { useId, useState, type KeyboardEvent } from "react";
import { cn } from "@sglara/cn";
import { getProblem, messageFor } from "@/api/errors";
import type { UserRef } from "@/api/types";
import useUserSearch, { MAX_QUERY_LENGTH } from "@/hooks/useUserSearch";
import { MAX_FEATURED_ARTISTS } from "@/utils/uploadRules";
import Avatar from "./Avatar";
import CloseButton from "./CloseButton";
import FieldError from "./FieldError";
import { FIELD_CLASSES } from "./Input";

interface ArtistPickerProps {
  selected: UserRef[];
  onChange: (selected: UserRef[]) => void;
  /** Never offered: the owner cannot also be a featured artist. */
  ownerId: number | undefined;
  error?: string;
}

const ArtistPicker: React.FC<ArtistPickerProps> = ({
  selected,
  onChange,
  ownerId,
  error,
}) => {
  const id = useId();
  const listId = `${id}-list`;
  const hintId = `${id}-hint`;
  const errorId = `${id}-error`;

  const [text, setText] = useState("");
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);

  const { searchable, users, error: searchError } = useUserSearch(text);
  const full = selected.length >= MAX_FEATURED_ARTISTS;
  const options = (users ?? []).filter(
    (user) =>
      user.userId !== ownerId &&
      !selected.some((s) => s.userId === user.userId),
  );
  const expanded = open && !full && searchable;
  const activeIndex = Math.min(active, options.length - 1);
  const optionId = (index: number) => `${id}-option-${index}`;

  const add = ({ userId, displayName, avatarUrl }: UserRef) => {
    onChange([...selected, { userId, displayName, avatarUrl }]);
    setText("");
    setActive(0);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.nativeEvent.isComposing) return;

    if (event.key === "ArrowDown" || event.key === "ArrowUp") {
      event.preventDefault();
      setOpen(true);
      if (options.length === 0) return;
      const step = event.key === "ArrowDown" ? 1 : -1;
      setActive((activeIndex + step + options.length) % options.length);
    } else if (event.key === "Enter" && text.trim()) {
      // Submitting now would save the form without the name still being typed.
      event.preventDefault();
      if (expanded && options[activeIndex]) add(options[activeIndex]);
    } else if (event.key === "Escape" && expanded) {
      // Also keeps a surrounding <dialog> open.
      event.preventDefault();
      event.stopPropagation();
      setOpen(false);
    }
  };

  const status = !expanded
    ? ""
    : searchError
      ? getProblem(searchError).code === "RATE_LIMITED"
        ? "Too many searches. Wait a moment and try again."
        : messageFor(searchError, "Could not search for artists.")
      : !users
        ? "Searching..."
        : options.length === 0
          ? "No matching artists."
          : "";

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-semibold text-fg-muted">
        Featured artists
      </label>

      {selected.length > 0 && (
        <ul aria-label="Selected featured artists" className="flex flex-wrap gap-2">
          {selected.map((artist) => (
            <li
              key={artist.userId}
              className="flex max-w-full items-center gap-2 rounded-full border border-line bg-raised py-1 pl-1 pr-1"
            >
              <Avatar user={artist} withHover={false} className="size-7 text-sm" />
              <span className="truncate text-sm font-semibold">
                {artist.displayName}
              </span>
              <CloseButton
                aria-label={`Remove ${artist.displayName}`}
                onClick={() =>
                  onChange(selected.filter((s) => s.userId !== artist.userId))
                }
                className="size-7"
              />
            </li>
          ))}
        </ul>
      )}

      <input
        id={id}
        type="text"
        role="combobox"
        aria-autocomplete="list"
        aria-expanded={expanded}
        aria-controls={listId}
        aria-activedescendant={
          expanded && options[activeIndex] ? optionId(activeIndex) : undefined
        }
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? `${hintId} ${errorId}` : hintId}
        autoComplete="off"
        // One more than the server's limit, for a leading "@".
        maxLength={MAX_QUERY_LENGTH + 1}
        placeholder={full ? "" : "Search by name, or @username"}
        disabled={full}
        value={text}
        onChange={(e) => {
          setText(e.target.value);
          setActive(0);
          setOpen(true);
        }}
        onFocus={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onKeyDown={onKeyDown}
        className={FIELD_CLASSES}
      />

      {/* In the flow of the page, not floating, so a scrolling dialog cannot clip it. */}
      <ul
        id={listId}
        role="listbox"
        aria-label="Matching artists"
        hidden={!expanded || options.length === 0}
        className="max-h-60 overflow-y-auto rounded-lg border border-line bg-panel py-1"
      >
        {options.map((user, index) => (
          <li
            key={user.userId}
            id={optionId(index)}
            role="option"
            aria-selected={index === activeIndex}
            // Keeps focus in the input, so the list is still there for the click.
            onMouseDown={(e) => e.preventDefault()}
            onMouseEnter={() => setActive(index)}
            onClick={() => add(user)}
            className={cn(
              "flex cursor-pointer items-center gap-3 px-3 py-2",
              index === activeIndex && "bg-hover",
            )}
          >
            <Avatar user={user} withHover={false} className="size-8 text-sm" />
            <span className="min-w-0">
              <span className="block truncate font-semibold">{user.displayName}</span>
              {user.username && (
                <span className="block truncate text-xs text-fg-muted">
                  @{user.username}
                </span>
              )}
            </span>
          </li>
        ))}
      </ul>

      <p role="status" className={cn("text-sm text-fg-muted", !status && "sr-only")}>
        {status}
      </p>
      <p id={hintId} className="text-xs text-fg-subtle">
        {full
          ? `You can add up to ${MAX_FEATURED_ARTISTS} featured artists.`
          : "Choose a result to add it."}
      </p>
      {error && <FieldError id={errorId}>{error}</FieldError>}
    </div>
  );
};

export default ArtistPicker;
