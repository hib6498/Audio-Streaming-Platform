import type { CSSProperties } from "react";

/** How much of a range slider's track is painted as filled. */
export const fillOf = (percent: number): CSSProperties =>
  ({ "--fill": `${Math.min(100, Math.max(0, percent))}%` }) as CSSProperties;
