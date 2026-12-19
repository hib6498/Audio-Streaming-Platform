import type { ButtonHTMLAttributes } from "react";
import { cn } from "@sglara/cn";
import Icon from "./Icon";

/** A real button, so it can be reached and used with the keyboard. */
const CloseButton: React.FC<ButtonHTMLAttributes<HTMLButtonElement>> = ({
  className,
  ...props
}) => (
  <button
    type="button"
    aria-label="Close"
    className={cn(
      "inline-flex size-10 items-center justify-center rounded-full text-fg-muted transition-colors hover:bg-hover hover:text-fg",
      className,
    )}
    {...props}
  >
    <Icon name="close" />
  </button>
);

export default CloseButton;
