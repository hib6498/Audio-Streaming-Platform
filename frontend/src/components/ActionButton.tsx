import type { ButtonHTMLAttributes, ReactNode } from "react";
import { cn } from "@sglara/cn";

type Variant = "primary" | "secondary" | "ghost" | "danger";

interface ButtonProps extends ButtonHTMLAttributes<HTMLButtonElement> {
  children: ReactNode;
  /** `primary` is the one main action of a view; use at most one per view. */
  variant?: Variant;
}

const VARIANTS: Record<Variant, string> = {
  primary:
    "bg-accent text-on-accent hover:bg-accent-strong font-semibold",
  secondary:
    "bg-raised text-fg border border-line-strong hover:bg-hover hover:border-fg-muted",
  ghost: "bg-transparent text-fg-muted hover:bg-hover hover:text-fg",
  danger: "bg-danger text-on-danger hover:brightness-110 font-semibold",
};

const ActionButton: React.FC<ButtonProps> = ({
  children,
  className,
  disabled,
  variant = "primary",
  type = "button",
  ...props
}) => {
  return (
    <button
      type={type}
      disabled={disabled}
      className={cn(
        "inline-flex min-h-11 w-full items-center justify-center gap-2 rounded-full px-6 py-2 text-base transition-colors duration-150 active:scale-[0.98] disabled:cursor-not-allowed disabled:opacity-50 disabled:active:scale-100",
        VARIANTS[variant],
        className,
      )}
      {...props}
    >
      {children}
    </button>
  );
};

export default ActionButton;
