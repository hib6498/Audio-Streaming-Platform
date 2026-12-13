import { Link } from "react-router-dom";
import { cn } from "@sglara/cn";
import RippleLogo from "@/components/RippleLogo";

/** The product name. Change it here and everywhere updates. */
export const BRAND_NAME = "Ripple";

interface BrandMarkProps {
  className?: string;
  /** Icon size classes, for example "size-8". */
  iconClassName?: string;
  /** Text size classes, for example "text-xl". */
  textClassName?: string;
  /** When set, the mark is a link to this path (a real <a>, keyboard focusable). */
  to?: string;
}

const BrandMark: React.FC<BrandMarkProps> = ({
  className,
  iconClassName = "size-8",
  textClassName = "text-xl",
  to,
}) => {
  const content = (
    <>
      <RippleLogo className={cn("text-accent", iconClassName)} />
      <span className={cn("font-semibold tracking-tight", textClassName)}>
        {BRAND_NAME}
      </span>
    </>
  );

  if (to) {
    return (
      <Link
        to={to}
        className={cn(
          "inline-flex items-center gap-2 rounded-md text-white hover:text-accent duration-200 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-accent",
          className,
        )}
      >
        {content}
      </Link>
    );
  }

  return (
    <div className={cn("inline-flex items-center gap-2", className)}>
      {content}
    </div>
  );
};

export default BrandMark;
