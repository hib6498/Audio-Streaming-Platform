import type { JSX, InputHTMLAttributes } from "react";
import { useState } from "react";
import { cn } from "@sglara/cn";

export const FIELD_CLASSES =
  "w-full rounded-lg border border-line-strong bg-panel px-3.5 py-2.5 text-fg placeholder:text-fg-subtle transition-colors hover:border-fg-muted focus:border-accent focus-visible:outline-2 focus-visible:outline-offset-0 focus-visible:outline-accent/60 aria-[invalid=true]:border-danger disabled:cursor-not-allowed disabled:opacity-50";

const Input = ({
  className,
  name,
  value,
  onChange,
  ...props
}: InputHTMLAttributes<HTMLInputElement>): JSX.Element => {
  const [internal, setInternal] = useState<string>(
    typeof value === "string" ? value : "",
  );

  return (
    <input
      type="text"
      name={name}
      className={cn(FIELD_CLASSES, className)}
      value={internal}
      onChange={(e) => {
        setInternal(e.target.value);
        onChange?.(e);
      }}
      {...props}
    />
  );
};

export default Input;
