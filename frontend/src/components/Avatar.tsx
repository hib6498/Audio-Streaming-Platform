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
  setDropDownRightBound?: (val: number) => void;
  user: Pick<UserRef, "displayName" | "avatarUrl">;
}

const sizeMap: Record<AvatarSize, { container: string; text: string }> = {
  small: { container: "size-10", text: "text-xl" },
  medium: { container: "size-15", text: "text-3xl" },
  large: { container: "size-45", text: "text-6xl" },
};

const Avatar: React.FC<AvatarProps> = ({
  size = "small",
  withHover = true,
  callback,
  label,
  setDropDownRightBound,
  user,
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
    "flex items-center justify-center text-center rounded-full overflow-hidden bg-cover ring-gray-500 dark:ring-white focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent",
    container,
    withHover && "cursor-pointer hover:ring-1 focus:ring-1",
  );
  const style = { backgroundColor: colorFromName(initial) };

  const content = showImage ? (
    <img
      src={src}
      alt=""
      onError={() => setFailedSrc(src)}
      className="object-cover w-full h-full"
    />
  ) : (
    <span className={cn("font-bold text-white pl-0.5", text)}>{initial}</span>
  );

  if (callback) {
    return (
      <button
        type="button"
        ref={setRef}
        onClick={callback}
        aria-label={label ?? user.displayName}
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
