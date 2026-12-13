import { cn } from "@sglara/cn";

interface RippleLogoProps {
  className?: string;
  /**
   * Pass a label only when the logo stands alone. Next to the "Ripple" text
   * it is decorative and is hidden from screen readers.
   */
  title?: string;
}

/**
 * Water ripple mark: a drop landing on the surface and three rings spreading
 * out from it. Drawn with `currentColor`, so the colour comes from the
 * surrounding text colour (for example `text-accent`).
 */
const RippleLogo: React.FC<RippleLogoProps> = ({ className, title }) => {
  return (
    <svg
      viewBox="0 0 48 48"
      fill="none"
      stroke="currentColor"
      strokeWidth="2.5"
      strokeLinecap="round"
      className={cn("shrink-0", className)}
      role={title ? "img" : undefined}
      aria-hidden={title ? undefined : true}
      aria-label={title}
      focusable="false"
    >
      <ellipse cx="24" cy="26" rx="8" ry="4" />
      <ellipse cx="24" cy="26" rx="15" ry="8" opacity="0.75" />
      <ellipse cx="24" cy="26" rx="22" ry="12" opacity="0.5" />
      <circle cx="24" cy="12" r="3.5" fill="currentColor" stroke="none" />
    </svg>
  );
};

export default RippleLogo;
