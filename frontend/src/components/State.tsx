import type { ReactNode } from "react";
import { cn } from "@sglara/cn";
import Icon, { type IconName } from "./Icon";

/** A pulsing placeholder block that keeps the layout from jumping while data loads. */
export const Skeleton: React.FC<{ className?: string }> = ({ className }) => (
  <div
    aria-hidden="true"
    className={cn("animate-pulse-soft rounded-lg bg-raised", className)}
  />
);

/** Announces itself to screen readers once, instead of every placeholder doing so. */
export const LoadingRegion: React.FC<{
  label: string;
  className?: string;
  children: ReactNode;
}> = ({ label, className, children }) => (
  <div role="status" aria-busy="true" aria-label={label} className={className}>
    {children}
  </div>
);

export const CardRailSkeleton: React.FC<{ round?: boolean }> = ({ round }) => (
  <LoadingRegion label="Loading" className="flex gap-4 overflow-hidden">
    {Array.from({ length: 6 }).map((_, i) => (
      <div key={i} className="w-40 shrink-0 space-y-3 sm:w-44">
        <Skeleton className={cn("aspect-square", round && "rounded-full")} />
        <Skeleton className="h-4 w-3/4" />
      </div>
    ))}
  </LoadingRegion>
);

export const TrackListSkeleton: React.FC<{ rows?: number }> = ({ rows = 5 }) => (
  <LoadingRegion label="Loading tracks" className="flex flex-col gap-1">
    {Array.from({ length: rows }).map((_, i) => (
      <div key={i} className="flex items-center gap-4 p-3">
        <Skeleton className="size-14 shrink-0" />
        <div className="flex-1 space-y-2">
          <Skeleton className="h-4 w-1/3" />
          <Skeleton className="h-3 w-1/5" />
        </div>
      </div>
    ))}
  </LoadingRegion>
);

interface MessageProps {
  icon?: IconName;
  title: string;
  children?: ReactNode;
  action?: ReactNode;
  tone?: "neutral" | "error";
  className?: string;
}

/** An empty or error state with a reason and, where there is one, a next step. */
export const StateMessage: React.FC<MessageProps> = ({
  icon = "note",
  title,
  children,
  action,
  tone = "neutral",
  className,
}) => (
  <div
    role={tone === "error" ? "alert" : "status"}
    className={cn(
      "flex flex-col items-center gap-2 rounded-card border border-dashed px-6 py-10 text-center",
      tone === "error" ? "border-danger/50" : "border-line",
      className,
    )}
  >
    <span
      className={cn(
        "mb-1 flex size-11 items-center justify-center rounded-full",
        tone === "error"
          ? "bg-danger-soft text-danger"
          : "bg-accent-soft text-accent",
      )}
    >
      <Icon name={tone === "error" ? "warning" : icon} />
    </span>
    <p className="font-display text-lg font-semibold">{title}</p>
    {children && <p className="max-w-prose text-fg-muted">{children}</p>}
    {action && <div className="mt-2">{action}</div>}
  </div>
);

/** A section heading that stays a real heading for screen readers. */
export const SectionHeading: React.FC<{
  id: string;
  children: ReactNode;
  aside?: ReactNode;
}> = ({ id, children, aside }) => (
  <div className="flex items-end justify-between gap-4">
    <h2 id={id} className="font-display text-2xl font-bold sm:text-3xl">
      {children}
    </h2>
    {aside}
  </div>
);
