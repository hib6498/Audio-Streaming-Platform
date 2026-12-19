import { useState } from "react";
import { cn } from "@sglara/cn";
import Icon from "./Icon";

interface CoverProps {
  src: string | undefined;
  className?: string;
  /** Round crop, used for people. */
  round?: boolean;
}

/** Artwork with a tidy fallback if the image is missing or fails to load. */
const Cover: React.FC<CoverProps> = ({ src, className, round }) => {
  const [failed, setFailed] = useState<string | null>(null);
  const ok = !!src && failed !== src;
  return (
    <div
      className={cn(
        "relative aspect-square overflow-hidden bg-raised",
        round ? "rounded-full" : "rounded-card",
        className,
      )}
    >
      {ok ? (
        <img
          src={src}
          alt=""
          loading="lazy"
          onError={() => setFailed(src)}
          className="size-full object-cover"
        />
      ) : (
        <span className="flex size-full items-center justify-center text-fg-subtle">
          <Icon name="note" className="size-1/3" />
        </span>
      )}
    </div>
  );
};

export default Cover;
