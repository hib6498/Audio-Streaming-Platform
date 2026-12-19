import { useEffect, useRef, useState } from "react";
import { cn } from "@sglara/cn";
import colorFromName from "@/lib/colorFromName";
import { resolveAuthUrl } from "@/api/urls";
import type { UserRef } from "@/api/types";

type AvatarSize = "small" | "medium" | "large";

interface AvatarProps {
  size?: AvatarSize;
  withHover?: boolean;
  /** When set the avatar is a button (keyboard focusable). */
  callback?: () => void;
  /** Accessible name when the avatar is a button. Defaults to the display name. */
  label?: string;
  /** Tells the caller whether a menu opened from this avatar is showing. */
  expanded?: boolean;
  setDropDownRightBound?: (val: number) => void;
  user: Pick<UserRef, "displayName" | "avatarUrl">;
  className?: string;
}

const sizeMap: Record<AvatarSize, { container: string; text: string }> = {
  small: { container: "size-10", text: "text-lg" },
  medium: { container: "size-14", text: "text-2xl" },
  large: { container: "size-32 sm:size-40", text: "text-5xl" },
};

const Avatar: React.FC<AvatarProps> = ({
  size = "small",
  withHover = true,
  callback,
  label,
  expanded,
  setDropDownRightBound,
  user,
  className,
}) => {
  const ref = useRef<HTMLElement | null>(null);
  const setRef = (el: HTMLElement | null) => {
    ref.current = el;
  };
  const initial = user.displayName[0]?.toUpperCase() ?? "";
  const { container, text } = sizeMap[size] ?? sizeMap.small;

  // The server always sends an avatar URL (a default image if none was set).
  // Initials are only the fallback when the image fails to load.
  const src = resolveAuthUrl(user.avatarUrl);
  const [failedSrc, setFailedSrc] = useState<string | null>(null);
  const showImage = !!src && failedSrc !== src;

  useEffect(() => {
    if (ref.current) {
      setDropDownRightBound?.(ref.current.getBoundingClientRect().right);
    }
  }, [setDropDownRightBound]);

  const classes = cn(
    "flex shrink-0 items-center justify-center overflow-hidden rounded-full bg-cover text-center ring-1 ring-white/10",
    container,
    withHover &&
      "cursor-pointer transition-shadow hover:ring-2 hover:ring-accent focus-visible:ring-2 focus-visible:ring-accent",
    className,
  );
  const style = { backgroundColor: colorFromName(initial) };

  const content = showImage ? (
    <img
      src={src}
      alt=""
      onError={() => setFailedSrc(src)}
      className="size-full object-cover"
    />
  ) : (
    <span className={cn("font-display font-bold text-white", text)}>
      {initial}
    </span>
  );

  if (callback) {
    return (
      <button
        type="button"
        ref={setRef}
        onClick={callback}
        aria-label={label ?? user.displayName}
        aria-expanded={expanded}
        className={classes}
        style={style}
      >
        {content}
      </button>
    );
  }

  return (
    <div ref={setRef} className={classes} style={style}>
      {content}
    </div>
  );
};

export default Avatar;
