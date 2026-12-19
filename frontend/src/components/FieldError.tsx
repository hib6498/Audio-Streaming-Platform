import type { ReactNode } from "react";
import { cn } from "@sglara/cn";
import Icon from "./Icon";

interface FieldErrorProps {
  id?: string;
  children: ReactNode;
  className?: string;
}

/** An error that is told by an icon and words, never by colour alone. */
const FieldError: React.FC<FieldErrorProps> = ({ id, children, className }) => (
  <p
    id={id}
    role="alert"
    className={cn("flex items-start gap-1.5 text-sm text-danger", className)}
  >
    <Icon name="warning" className="mt-0.5 size-4" />
    <span>{children}</span>
  </p>
);

export default FieldError;
