import { useId, type TextareaHTMLAttributes } from "react";
import { cn } from "@sglara/cn";
import { FIELD_CLASSES } from "./Input";
import FieldError from "./FieldError";

interface LabelTextAreaProps {
  name: string;
  label: string;
  error?: string;
  /** Shown as "12/500" under the field when set. */
  maxLength?: number;
  value: string;
  onChange: (value: string) => void;
  textAreaProps?: TextareaHTMLAttributes<HTMLTextAreaElement>;
}

const LabelTextArea: React.FC<LabelTextAreaProps> = ({
  name,
  label,
  error,
  maxLength,
  value,
  onChange,
  textAreaProps,
}) => {
  const id = useId();
  const errorId = `${id}-error`;

  return (
    <div className="flex flex-col gap-1.5">
      <label htmlFor={id} className="text-sm font-semibold text-fg-muted">
        {label}
      </label>
      <textarea
        id={id}
        name={name}
        rows={4}
        value={value}
        maxLength={maxLength}
        onChange={(e) => onChange(e.currentTarget.value)}
        aria-invalid={error ? true : undefined}
        aria-describedby={error ? errorId : undefined}
        className={cn(FIELD_CLASSES, "resize-y")}
        {...textAreaProps}
      />
      {maxLength !== undefined && (
        <p className="text-right text-xs text-fg-subtle">
          {value.length}/{maxLength}
        </p>
      )}
      {error && <FieldError id={errorId}>{error}</FieldError>}
    </div>
  );
};

export default LabelTextArea;
